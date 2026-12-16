// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/** Stable TV launcher component. Dalvik must never resolve a class in the modern DEXes. */
public final class MainActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (isTaskRoot() || !Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            startActivity(new Intent().setClassName(this, RuntimeRoute.home(Build.VERSION.SDK_INT)));
        }
        finish();
    }
}
