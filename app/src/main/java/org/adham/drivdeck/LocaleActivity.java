package org.adham.drivdeck;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;

public class LocaleActivity extends Activity {
    private int localeGeneration;
    private int themeGeneration;
    private boolean lastDark;

    @Override
    protected void attachBaseContext(Context newBase) {
        localeGeneration = LocaleHelper.getGeneration();
        themeGeneration = Theme.getGeneration();
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        lastDark = Theme.isDark(this);
        Theme.applyWindow(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (localeGeneration != LocaleHelper.getGeneration()) {
            localeGeneration = LocaleHelper.getGeneration();
            recreate();
            return;
        }
        if (themeGeneration != Theme.getGeneration()) {
            themeGeneration = Theme.getGeneration();
            recreate();
            return;
        }
        boolean dark = Theme.isDark(this);
        if (dark != lastDark) {
            lastDark = dark;
            recreate();
        }
    }
}
