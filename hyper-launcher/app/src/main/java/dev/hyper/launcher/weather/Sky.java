package dev.hyper.launcher.weather;

/** The kinds of sky the dashboard can paint, from WMO weather codes. */
public enum Sky {
    CLEAR("Clear", "Sunny"), PARTLY("Partly cloudy", "Partly cloudy"),
    CLOUDY("Cloudy", "Cloudy"), FOG("Fog", "Fog"), DRIZZLE("Drizzle", "Drizzle"),
    RAIN("Rain", "Rain"), STORM("Thunderstorm", "Thunderstorm"), SNOW("Snow", "Snow");

    private final String night, day;

    Sky(String night, String day) {
        this.night = night;
        this.day = day;
    }

    public String label(boolean isDay) {
        return isDay ? day : night;
    }

    public static Sky of(int code) {
        if (code <= 0) return CLEAR;
        if (code <= 2) return PARTLY;
        if (code == 3) return CLOUDY;
        if (code <= 48) return FOG;
        if (code <= 57) return DRIZZLE;
        if (code <= 67) return RAIN;
        if (code <= 77) return SNOW;
        if (code <= 82) return RAIN;
        if (code <= 86) return SNOW;
        return STORM;
    }
}
