// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import com.hgtv.star.core.CatalogPage;
import com.hgtv.star.core.ContentType;
import com.hgtv.star.core.RequestScope;
import com.hgtv.star.core.SearchSuggestion;
import com.hgtv.star.core.SearchTitles;
import com.hgtv.star.core.Series;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class CatalogSearch {
    private final CatalogClient client;
    private final PinyinTitles pinyin;
    private final String query;
    private final String key;
    private final String roman;
    private final Map<String, Series> matched = new LinkedHashMap<String, Series>();
    private final Map<String, Integer> scores = new LinkedHashMap<String, Integer>();

    CatalogSearch(CatalogClient client, PinyinTitles pinyin, String query) {
        this.client = client;
        this.pinyin = pinyin;
        this.query = query;
        key = SearchTitles.INSTANCE.key(query);
        roman = PinyinTitles.normalizeQuery(query);
    }

    CatalogPage read(int page, List<Series> known) {
        boolean answered = false;
        if (page == 1) {
            for (Series item : known) add(item);
            try {
                List<SearchSuggestion> suggestions = RequestScope.Companion.withDeadline(deadline(),
                    () -> client.repository.suggestions(query, 20));
                answered = true;
                for (SearchSuggestion suggestion : suggestions) add(suggestion.getSeries());
            } catch (Exception unavailable) { RequestScope.Companion.ensureActive(); }

            if (matched.isEmpty()) {
                try {
                    CatalogPage extra = RequestScope.Companion.withDeadline(deadline(),
                        () -> roman.isEmpty() ? client.repository.televisionWebsiteSearch(query) : client.home(1));
                    answered = true;
                    for (Series item : extra.getItems()) add(item);
                } catch (Exception unavailable) { RequestScope.Companion.ensureActive(); }
            }
            if (!matched.isEmpty()) return results(true);
        }

        int catalogPage = Math.max(1, page - 1);
        boolean more = false;
        for (ContentType type : ContentType.values()) {
            RequestScope.Companion.ensureActive();
            try {
                CatalogPage entries = RequestScope.Companion.withDeadline(deadline(), () -> client.catalog(type, catalogPage));
                answered = true;
                more |= entries.getHasMore();
                for (Series item : entries.getItems()) add(item);
            } catch (Exception unavailable) { RequestScope.Companion.ensureActive(); }
        }
        if (!answered) throw new IllegalStateException("暂时无法连接搜索服务");
        return results(more && catalogPage < 100);
    }

    private static long deadline() { return System.nanoTime() + TimeUnit.SECONDS.toNanos(3); }

    private void add(Series item) {
        if (item == null || key.isEmpty() || matched.containsKey(item.getId())) return;
        String title = SearchTitles.INSTANCE.key(item.getTitle());
        int score = title.equals(key) ? 0 : title.startsWith(key) ? 10 : title.contains(key) ? 20
            : roman.isEmpty() ? PinyinTitles.NO_MATCH : pinyin.score(roman, item.getTitle());
        if (score == PinyinTitles.NO_MATCH) return;
        scores.put(item.getId(), score);
        matched.put(item.getId(), item);
    }

    private CatalogPage results(boolean more) {
        List<Series> items = new ArrayList<Series>(matched.values());
        Collections.sort(items, (first, second) -> scores.get(first.getId()) - scores.get(second.getId()));
        return new CatalogPage(items, more, null);
    }
}
