package org.adham.drivdeck;

import android.app.Activity;
import android.content.Context;

public class LocaleActivity extends Activity {
    private int localeGeneration;

    @Override
    protected void attachBaseContext(Context newBase) {
        localeGeneration = LocaleHelper.getGeneration();
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (localeGeneration != LocaleHelper.getGeneration()) {
            localeGeneration = LocaleHelper.getGeneration();
            recreate();
        }
    }
}
