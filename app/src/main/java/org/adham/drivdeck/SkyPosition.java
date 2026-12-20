package org.adham.drivdeck;

/**
 * Where the sun and the moon actually are in the sky, from a place and a moment.
 *
 * <p>The maths is the truncated low-precision series from the Astronomical Almanac: good to a
 * fraction of a degree, which is far more than a drawn sky needs, and it runs on a plain JVM so the
 * numbers can be asserted instead of trusted.
 */
public final class SkyPosition {
    /** A body's place in the sky, in degrees: 0 altitude is the horizon, 90 is overhead. */
    public static final class Body {
        public final double altitude;
        public final double azimuth;
        /** Lit share of the disc, 0 for a new moon and 1 for a full one. */
        public final double illumination;
        public final boolean waxing;

        Body(double altitude, double azimuth, double illumination, boolean waxing) {
            this.altitude = altitude;
            this.azimuth = azimuth;
            this.illumination = illumination;
            this.waxing = waxing;
        }

        /** True when the body is above the horizon. */
        public boolean isUp() {
            return altitude > 0;
        }

        /** How far into the day or night the crossing has got, for placing it along the arc. */
        public double crossing() {
            return clamp01((azimuth - 90) / 180.0);
        }
    }

    /** Civil twilight: the sun is below the horizon but the road is still readable. */
    public static final double CIVIL_TWILIGHT = -6.0;
    /** Nautical twilight, dark enough that the lamps are wanted. */
    public static final double LAMPS_AT = -4.0;

    private static final double J2000 = 2451545.0;

    private SkyPosition() {
    }

    public static Body sun(long utcMillis, double latitudeDeg, double longitudeDeg) {
        double[] equatorial = sunEquatorial(centuries(utcMillis));
        double[] horizon = horizon(equatorial[0], equatorial[1],
                latitudeDeg, longitudeDeg, utcMillis);
        return new Body(horizon[0], horizon[1], 1, false);
    }

    public static Body moon(long utcMillis, double latitudeDeg, double longitudeDeg) {
        double t = centuries(utcMillis);
        double[] lunar = moonEquatorial(t);
        double elongation = norm360(lunar[2] - eclipticLongitude(t));
        double[] horizon = horizon(lunar[0], lunar[1], latitudeDeg, longitudeDeg, utcMillis);
        return new Body(horizon[0], horizon[1], illumination(elongation), elongation < 180);
    }

    /** Local sidereal time, then the hour angle, then the horizon system. */
    private static double[] horizon(double rightAscensionDeg, double declinationDeg,
                                    double latitudeDeg, double longitudeDeg, long utcMillis) {
        double hourAngle = norm360(gmst(utcMillis) + longitudeDeg - rightAscensionDeg);
        return new double[]{altitude(hourAngle, declinationDeg, latitudeDeg),
                azimuth(hourAngle, declinationDeg, latitudeDeg)};
    }

    /** Julian date for an instant in UTC; 2000-01-01 12:00 is exactly 2451545.0. */
    public static double julianDay(long utcMillis) {
        return utcMillis / 86400000.0 + 2440587.5;
    }

    private static double centuries(long utcMillis) {
        return (julianDay(utcMillis) - J2000) / 36525.0;
    }

    /** Greenwich mean sidereal time in degrees. */
    public static double gmst(long utcMillis) {
        double d = julianDay(utcMillis) - J2000;
        double t = d / 36525.0;
        return norm360(280.46061837 + 360.98564736629 * d
                + 0.000387933 * t * t - t * t * t / 38710000.0);
    }

    /** {right ascension, declination} of the sun, in degrees. */
    private static double[] sunEquatorial(double t) {
        double longitude = eclipticLongitude(t);
        double obliquity = Math.toRadians(meanObliquity(t) + 0.00256
                * Math.cos(Math.toRadians(125.04 - 1934.136 * t)));
        double rad = Math.toRadians(longitude);
        double rightAscension = Math.toDegrees(Math.atan2(
                Math.cos(obliquity) * Math.sin(rad), Math.cos(rad)));
        double declination = Math.toDegrees(Math.asin(
                Math.sin(obliquity) * Math.sin(rad)));
        return new double[]{norm360(rightAscension), declination};
    }

    /** Apparent ecliptic longitude of the sun, in degrees. */
    private static double eclipticLongitude(double t) {
        double mean = norm360(280.46646 + t * (36000.76983 + t * 0.0003032));
        double anomaly = Math.toRadians(norm360(357.52911 + t * (35999.05029 - 0.0001537 * t)));
        double centre = Math.sin(anomaly) * (1.914602 - t * (0.004817 + 0.000014 * t))
                + Math.sin(2 * anomaly) * (0.019993 - 0.000101 * t)
                + Math.sin(3 * anomaly) * 0.000289;
        double trueLongitude = mean + centre;
        double omega = 125.04 - 1934.136 * t;
        return norm360(trueLongitude - 0.00569 - 0.00478 * Math.sin(Math.toRadians(omega)));
    }

    private static double meanObliquity(double t) {
        return 23 + (26.2129 - t * (1.537 + t * (0.002003 - 0.0000000319 * t))) / 60.0;
    }

    /** {right ascension, declination, ecliptic longitude} of the moon, in degrees. */
    private static double[] moonEquatorial(double t) {
        double meanLong = norm360(218.3164477 + 481267.88123421 * t
                - 0.0015786 * t * t + t * t * t / 538841.0);
        double anomaly = Math.toRadians(norm360(134.9633964 + 477198.8675055 * t
                + 0.0087414 * t * t + t * t * t / 69699.0 - t * t * t * t / 14712000.0));
        double argument = Math.toRadians(norm360(93.2720950 + 483202.0175233 * t
                - 0.0036539 * t * t - t * t * t / 3526000.0 + t * t * t * t / 863310000.0));
        double longitude = norm360(meanLong + 6.289 * Math.sin(anomaly));
        double latitude = 5.128 * Math.sin(argument);
        double obliquity = Math.toRadians(meanObliquity(t));
        double rad = Math.toRadians(longitude);
        double lat = Math.toRadians(latitude);
        double rightAscension = Math.toDegrees(Math.atan2(
                Math.sin(rad) * Math.cos(obliquity) - Math.tan(lat) * Math.sin(obliquity),
                Math.cos(rad)));
        double declination = Math.toDegrees(Math.asin(
                Math.sin(lat) * Math.cos(obliquity)
                        + Math.cos(lat) * Math.sin(obliquity) * Math.sin(rad)));
        return new double[]{norm360(rightAscension), declination, longitude};
    }

    /** Altitude for an hour angle, a declination and an observer's latitude, all in degrees. */
    public static double altitude(double hourAngleDeg, double declinationDeg, double latitudeDeg) {
        double h = Math.toRadians(hourAngleDeg);
        double d = Math.toRadians(declinationDeg);
        double phi = Math.toRadians(latitudeDeg);
        return Math.toDegrees(Math.asin(clampRange(
                Math.sin(phi) * Math.sin(d) + Math.cos(phi) * Math.cos(d) * Math.cos(h))));
    }

    /** Bearing from true north, clockwise, for the same triangle. */
    public static double azimuth(double hourAngleDeg, double declinationDeg, double latitudeDeg) {
        double h = Math.toRadians(hourAngleDeg);
        double d = Math.toRadians(declinationDeg);
        double phi = Math.toRadians(latitudeDeg);
        double east = Math.sin(h);
        double north = Math.cos(h) * Math.sin(phi) - Math.tan(d) * Math.cos(phi);
        return norm360(Math.toDegrees(Math.atan2(east, north)) + 180.0);
    }

    /** Lit share of the moon for an elongation between it and the sun. */
    public static double illumination(double elongationDeg) {
        return (1 - Math.cos(Math.toRadians(norm360(elongationDeg)))) / 2.0;
    }

    private static double norm360(double value) {
        double out = value % 360.0;
        return out < 0 ? out + 360.0 : out;
    }

    private static double clampRange(double value) {
        return Math.max(-1, Math.min(1, value));
    }

    private static double clamp01(double value) {
        return Math.max(0, Math.min(1, value));
    }
}
