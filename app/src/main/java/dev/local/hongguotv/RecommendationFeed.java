package dev.local.hongguotv;

import com.hgtv.star.core.CatalogPage;
import com.hgtv.star.core.RankBoard;
import com.hgtv.star.core.Series;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class RecommendationFeed {
    private final List<Series> items = new ArrayList<>();
    private final Set<String> ids = new HashSet<>();
    final RankBoard board;
    private int position = -1;
    private int nextPage = 1;
    private boolean hasMore = true;

    RecommendationFeed(RankBoard board) {
        this.board = board;
    }

    Series current() { return position < 0 ? null : items.get(position); }
    int nextPage() { return nextPage; }
    boolean hasMore() { return hasMore; }
    boolean nearEnd() { return items.size() - position <= 3; }

    void append(CatalogPage page) {
        for (Series item : page.getItems()) {
            if (ids.add(item.getId())) items.add(item);
        }
        hasMore = page.getHasMore() && nextPage < 100;
        nextPage++;
    }

    boolean move(int offset) {
        int target = position + offset;
        if (target < 0 || target >= items.size()) return false;
        position = target;
        return true;
    }
}
