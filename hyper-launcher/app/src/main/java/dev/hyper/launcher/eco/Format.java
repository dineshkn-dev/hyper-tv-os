package dev.hyper.launcher.eco;

import java.util.Locale;

/** How the dashboard writes durations and quantities. */
final class Format {

    private Format() {}

    static String time(long ms) {
        long minutes = Math.round(ms / 60000d);
        return minutes < 60 ? minutes + "m" : minutes / 60 + "h " + minutes % 60 + "m";
    }

    static String co2(double kg) {
        if (kg >= 10) return Math.round(kg) + " kg";
        return kg < 1 ? Math.round(kg * 1000) + " g"
                : String.format(Locale.getDefault(), "%.2f kg", kg);
    }

    static String energy(double kwh) {
        return kwh < 1 ? Math.round(kwh * 1000) + " Wh"
                : String.format(Locale.getDefault(), "%.2f kWh", kwh);
    }

    static String one(double v) {
        return v >= 100 ? String.valueOf(Math.round(v))
                : String.format(Locale.getDefault(), "%.1f", v);
    }

    /** Electricity units (kWh) with enough precision for a few hours of TV. */
    static String one2(double units) {
        return String.format(Locale.getDefault(), units < 10 ? "%.2f" : "%.1f", units);
    }

    static String money(double rupees) {
        return rupees < 10 ? String.format(Locale.getDefault(), "%.1f", rupees)
                : String.format(Locale.getDefault(), "%,d", Math.round(rupees));
    }
}
