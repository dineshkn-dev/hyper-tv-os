package dev.hyper.launcher.eco;

/**
 * Every constant behind the Eco dashboard, in one place.
 *
 * <pre>
 * TV energy      kWh = watts x hours the screen was on / 1000
 * Streaming      kWh = 0.0216 x hours in streaming apps
 * CO2            kg  = kWh x grid intensity
 * </pre>
 */
public final class Carbon {

    /**
     * India's weighted average grid intensity, kg CO2 per kWh: Central
     * Electricity Authority CO2 Baseline Database v22.0, FY 2025-26.
     */
    public static final double GRID_KG_PER_KWH = 0.675;

    /**
     * Data centres and networks for one hour of streaming. Carbon Brief's 2020
     * analysis of 2019 viewing puts the whole hour at about 0.077 kWh, of which
     * 28% is transmission (23%) and data centres (5%). The viewing device is
     * left out here because the TV is counted separately.
     */
    public static final double STREAM_KWH_PER_HOUR = 0.077 * 0.28;

    /** A mature tree absorbs roughly 14 to 22 kg of CO2 a year; 18 is used. */
    public static final double TREE_KG_PER_YEAR = 18;

    /** Assumed energy for one full phone charge. */
    public static final double PHONE_CHARGE_KWH = 0.015;

    /** Selectable on-mode power for the TV, in watts. */
    public static final int[] WATTS = {55, 75, 95, 115, 140};
    /** Mid-point of published figures for 55-inch 4K sets (about 53 to 112 W). */
    public static final int DEFAULT_WATTS = 95;

    /** Selectable electricity prices, rupees per unit (1 unit = 1 kWh). */
    public static final int[] RUPEES = {5, 6, 7, 8, 9, 10, 12};
    public static final int DEFAULT_RUPEES = 8;
    /** The lowest power setting, used to show what a dimmer picture would save. */
    public static final int ECO_WATTS = 55;
    /** A common LED bulb, for putting energy in familiar terms. */
    public static final double BULB_WATTS = 9;

    private Carbon() {}

    public static double tvKwh(long screenMs, int watts) {
        return watts * hours(screenMs) / 1000;
    }

    public static double streamKwh(long streamingMs) {
        return STREAM_KWH_PER_HOUR * hours(streamingMs);
    }

    public static double kg(double kwh) {
        return kwh * GRID_KG_PER_KWH;
    }

    /** Days one tree needs to absorb {@code kg} of CO2. */
    public static double treeDays(double kg) {
        return kg / (TREE_KG_PER_YEAR / 365);
    }

    private static double hours(long ms) {
        return ms / 3_600_000d;
    }
}
