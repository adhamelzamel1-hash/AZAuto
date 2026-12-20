package org.adham.drivdeck;

/**
 * The one table that turns a WMO code, the daylight and the airborne dust into what the weather is
 * called, which photo sits behind it and what the animated layer draws on top. The phone card, the
 * car scene and the tests all read the same rows, so a partly cloudy evening cannot look like two
 * different weathers on the two screens.
 */
public final class WeatherCodes {
    /** What the animated layer draws over the photo. */
    public enum Scene {
        SUNNY,
        CLOUDS,
        CLOUDY_NIGHT,
        NIGHT,
        FOG,
        DUST,
        RAIN_LIGHT,
        RAIN_HEAVY,
        SNOW,
        THUNDER
    }

    /** Where in the day we are, which decides the colour the sky is lit with. */
    public enum Phase {
        SUNRISE,
        MORNING,
        DAY,
        SUNSET,
        NIGHT
    }

    /** Airborne load where sand starts to matter, and the load that fills the sky. */
    public static final double DUST_ONSET = 120;
    public static final double DUST_FULL = 500;
    /** Past this load the air is not merely dusty, it is a sandstorm. */
    public static final double SANDSTORM = 350;
    /** How close to sunrise or sunset the sky still counts as being in that moment. */
    private static final int PHASE_WINDOW = 45;

    private WeatherCodes() {
    }

    /**
     * The name of the condition. Rain is split into light and heavy because the scene shows them
     * differently, and dust wins over a clear-sky code, which is the only way a sand storm gets a
     * name at all: WMO has no code for it.
     */
    public static int descriptionRes(int code, double dust) {
        if (code <= 3 && dust >= SANDSTORM) {
            return R.string.weather_sandstorm;
        }
        if (code <= 3 && dust >= DUST_ONSET) {
            return R.string.weather_dust;
        }
        if (code == 0) {
            return R.string.weather_clear;
        }
        if (code == 1) {
            return R.string.weather_mainly_clear;
        }
        if (code == 2) {
            return R.string.weather_partly_cloudy;
        }
        if (code == 3) {
            return R.string.weather_overcast;
        }
        if (code == 45 || code == 48) {
            return R.string.weather_fog;
        }
        if (code >= 51 && code <= 57) {
            return R.string.weather_drizzle;
        }
        if (code == 61 || code == 80) {
            return R.string.weather_light_rain;
        }
        if (code == 62 || code == 81) {
            return R.string.weather_rain;
        }
        if (code >= 63 && code <= 67 || code == 82) {
            return R.string.weather_heavy_rain;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return R.string.weather_snow;
        }
        if (code >= 95 && code <= 99) {
            return R.string.weather_thunderstorm;
        }
        return R.string.weather_unknown;
    }

    /**
     * The photo for a condition. Only the times of day that change the light of an open sky get a
     * say here; a day that is already overcast or raining keeps the photo its condition asked for.
     */
    public static int backgroundRes(int code, Phase phase, double dust) {
        boolean daylight = phase != Phase.NIGHT;
        if (dust >= DUST_ONSET && code <= 3) {
            return R.drawable.weather_fog;
        }
        if (code <= 1) {
            if (phase == Phase.SUNRISE || phase == Phase.SUNSET) {
                return R.drawable.weather_sunny;
            }
            return daylight ? R.drawable.weather_sunny : R.drawable.weather_clear_night;
        }
        if (code == 2) {
            return daylight ? R.drawable.weather_partly_cloudy : R.drawable.weather_clear_night;
        }
        if (code == 3) {
            return R.drawable.weather_overcast;
        }
        if (code == 45 || code == 48) {
            return R.drawable.weather_fog;
        }
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
            return R.drawable.weather_rain;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return R.drawable.weather_snow;
        }
        if (code >= 95 && code <= 99) {
            return R.drawable.weather_thunder;
        }
        return R.drawable.weather_overcast;
    }

    /**
     * The photo a hand-picked scene deserves, for the case where the user asked for a weather the
     * sky is not having. It stays inside the same eight photos, so a chosen scene cannot show art
     * that the automatic card would never have used.
     */
    public static int photoFor(Scene scene, boolean daylight) {
        switch (scene) {
            case SUNNY:
                return daylight ? R.drawable.weather_sunny : R.drawable.weather_clear_night;
            case CLOUDS:
                return R.drawable.weather_partly_cloudy;
            case CLOUDY_NIGHT:
            case NIGHT:
                return R.drawable.weather_clear_night;
            case FOG:
            case DUST:
                return R.drawable.weather_fog;
            case RAIN_LIGHT:
            case RAIN_HEAVY:
                return R.drawable.weather_rain;
            case SNOW:
                return R.drawable.weather_snow;
            case THUNDER:
                return R.drawable.weather_thunder;
            default:
                return R.drawable.weather_overcast;
        }
    }

    /**
     * Which animated scene a condition needs. Light rain falls slower and straighter than dense
     * rain, and dust is the only thing that outranks the code: a sand storm arrives under a sky the
     * WMO table still calls clear.
     */
    public static Scene sceneFor(int code, Phase phase, double dust) {
        boolean daylight = phase != Phase.NIGHT;
        if (dust >= DUST_ONSET && code <= 3) {
            return Scene.DUST;
        }
        if (code == 45 || code == 48) {
            return Scene.FOG;
        }
        if (code >= 95 && code <= 99) {
            return Scene.THUNDER;
        }
        if (code == 71 || code == 73 || code == 75 || code == 77
                || code == 85 || code == 86) {
            return Scene.SNOW;
        }
        if (isRain(code)) {
            return heavyRain(code) ? Scene.RAIN_HEAVY : Scene.RAIN_LIGHT;
        }
        if (code == 2 || code == 3) {
            return daylight ? Scene.CLOUDS : Scene.CLOUDY_NIGHT;
        }
        return daylight ? Scene.SUNNY : Scene.NIGHT;
    }

    /**
     * Splits the day around the two moments the provider reports. Without a sunrise or a sunset the
     * caller only knows day and night, and that is what comes back.
     */
    public static Phase phaseFor(int minutesOfDay, int sunriseMinutes, int sunsetMinutes) {
        if (sunriseMinutes < 0 || sunsetMinutes < 0 || sunsetMinutes <= sunriseMinutes) {
            return minutesOfDay >= 360 && minutesOfDay < 1200 ? Phase.DAY : Phase.NIGHT;
        }
        if (Math.abs(minutesOfDay - sunriseMinutes) <= PHASE_WINDOW) {
            return Phase.SUNRISE;
        }
        if (Math.abs(minutesOfDay - sunsetMinutes) <= PHASE_WINDOW) {
            return Phase.SUNSET;
        }
        if (minutesOfDay > sunriseMinutes + PHASE_WINDOW
                && minutesOfDay < sunsetMinutes - PHASE_WINDOW) {
            return minutesOfDay < 720 ? Phase.MORNING : Phase.DAY;
        }
        return Phase.NIGHT;
    }

    /**
     * The same, for a caller that also knows what the provider says about the sun. Daylight that runs
     * past the clock window — a northern summer — is still day, never a night scene.
     */
    public static Phase phaseFor(int minutesOfDay, int sunriseMinutes, int sunsetMinutes,
            boolean isDay) {
        if (!isDay) {
            return Phase.NIGHT;
        }
        Phase phase = phaseFor(minutesOfDay, sunriseMinutes, sunsetMinutes);
        return phase == Phase.NIGHT ? Phase.DAY : phase;
    }

    /**
     * The sky with no photo under it: the two ends of the day keep their warmth and a night stays
     * dark enough for the stars the scene will add.
     */
    public static int[] skyColors(Phase phase) {
        switch (phase) {
            case SUNRISE:
                return new int[]{0xFFFFC98A, 0xFFF6E9D6};
            case SUNSET:
                return new int[]{0xFFE88C55, 0xFF33436C};
            case MORNING:
                return new int[]{0xFFA9CFEF, 0xFFF1EADA};
            case NIGHT:
                return new int[]{0xFF0A1224, 0xFF1C2A46};
            default:
                return new int[]{0xFF8FC4F0, 0xFFE0EEFB};
        }
    }

    /** How far the sky is into the sand: zero where it starts, one when it fills the view. */
    public static float dustStrength(double dust) {
        return (float) Math.max(0, Math.min(1,
                (dust - DUST_ONSET) / (DUST_FULL - DUST_ONSET)));
    }

    public static boolean isRain(int code) {
        return code >= 51 && code <= 67 || code >= 80 && code <= 82;
    }

    /** Dense rain, freezing rain and violent showers: the ones that need every drop on screen. */
    public static boolean heavyRain(int code) {
        return code >= 55 && code <= 57
                || code >= 63 && code <= 67
                || code == 82;
    }

    /** The warm veil drawn low in the sky at the two ends of the day, or null when there is none. */
    public static int[] skyTint(Phase phase) {
        switch (phase) {
            case SUNRISE:
                return new int[]{0x00FFD9A0, 0x40FFA85C, 0x10F2F7FF};
            case SUNSET:
                return new int[]{0x00FFB27A, 0x4CFF7A3C, 0x2A20304E};
            case MORNING:
                return new int[]{0x00CFE8FF, 0x14FFE6C0, 0x00FFFFFF};
            case NIGHT:
                return new int[]{0x000A1226, 0x2E0A1226, 0x40060B18};
            default:
                return null;
        }
    }
}
