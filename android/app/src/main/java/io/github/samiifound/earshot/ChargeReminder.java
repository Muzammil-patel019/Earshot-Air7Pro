package io.github.samiifound.earshot;

/**
 * Works out in the evening whether the earbuds and the case will last through tomorrow. The numbers
 * are the same as in charge_reminder.py on the PC.
 */
final class ChargeReminder {
    static final int[] HOURS = {20, 21, 22};
    static final float RATED_LIFE = 390; // minutes with noise cancelling, from realme's figures
    static final int LOOK_BACK = 14;
    private static final int CASE_CHARGES = 3; // for both buds, from the same figures
    private static final int LOW_CASE = 15;
    private static final int ENOUGH_DAYS = 3; // with listening, out of the last LOOK_BACK
    private static final float MARGIN = 1.5f; // tomorrow may be a longer day than usual

    enum Advice { NONE, CHARGE_CASE, USE_CASE }

    private ChargeReminder() {}

    /** How long someone listens on a day they listen at all, or null if there are too few. */
    static Float usual(float[] minutes) {
        float total = 0;
        int days = 0;
        for (float day : minutes) {
            if (day < 5) continue;
            total += day;
            days++;
        }
        return days < ENOUGH_DAYS ? null : total / days;
    }

    /** Minutes of sound left. box is null if the case hasn't reported lately. */
    static float left(int level, Integer box, float life) {
        return (level + (box == null ? 0 : box * CASE_CHARGES)) / 100f * life;
    }

    static Advice advice(int level, Integer box, float life, Float usual) {
        float left = left(level, box, life);
        if (box == null) {
            return usual == null || left >= usual ? Advice.NONE : Advice.USE_CASE;
        }
        boolean enough = box > LOW_CASE && (usual == null || left >= usual * MARGIN);
        return enough ? Advice.NONE : Advice.CHARGE_CASE;
    }

    static String inWords(float minutes) {
        int rounded = Math.max(10, Math.round(minutes / 10) * 10);
        int hours = rounded / 60;
        int rest = rounded % 60;
        return hours == 0 ? rest + "m" : rest == 0 ? hours + "h" : hours + "h " + rest + "m";
    }
}
