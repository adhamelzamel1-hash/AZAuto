package org.adham.drivdeck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

public final class WeatherBackdrop {
    private static final LruCache<Integer, Bitmap> CACHE = new LruCache<>(3);

    private WeatherBackdrop() {
    }

    public static Bitmap load(Context context, int resource) {
        Bitmap cached = CACHE.get(resource);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bitmap = BitmapFactory.decodeResource(context.getResources(), resource, options);
        if (bitmap != null) {
            CACHE.put(resource, bitmap);
        }
        return bitmap;
    }
}
