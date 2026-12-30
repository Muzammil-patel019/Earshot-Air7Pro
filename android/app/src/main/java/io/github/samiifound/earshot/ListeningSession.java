package io.github.samiifound.earshot;

/** All times are elapsed realtime, never wall-clock timestamps. One monitored output only. */
final class ListeningSession {
    static final long MINUTE = 60000L;
    static final int FADE_SECONDS = 30;
    private long deadline, lastSample, quietSince, played, lastGame;
    private boolean wasPlaying;
    String category = "";
    int attenuation;

    static float[] preset(String name) {
        switch (name) {
            case "Gaming": return new float[]{-3,-2,-1,0,0,1,3,2,1,0};
            case "Movies": return new float[]{3,2,1,-1,-1,1,2,2,0,0};
            case "Podcast": return new float[]{-4,-3,-1,0,1,2,2,1,-1,-2};
            case "Music": return new float[]{2,2,1,0,-1,0,1,1,2,1};
            default: return null;
        }
    }

    void reset() {
        deadline = lastGame = 0;
        attenuation = 0;
        category = "";
        resetBreak();
    }

    void resetBreak() {
        played = quietSince = lastSample = 0;
        wasPlaying = false;
    }

    void timer(long now, int minutes) {
        deadline = minutes == 0 ? 0 : now + minutes * MINUTE;
    }

    long remaining(long now) { return Math.max(0, deadline - now); }
    boolean armed() { return deadline != 0; }

    // A stale wake-up must never pause the next listening session.
    boolean expire(long now) {
        if (!armed() || now < deadline) return false;
        long late = now - deadline;
        deadline = 0;
        return late < MINUTE;
    }

    int fade(long now) {
        long left = remaining(now);
        return left == 0 ? 0 : (int)Math.max(0, FADE_SECONDS - left / 1000);
    }

    boolean breakDue(long now, boolean playing, int minutes) {
        if (minutes <= 0) { resetBreak(); return false; }
        long delta = now - lastSample;
        // Discard gaps where Android suspended the process.
        if (delta > MINUTE || delta < 0) played = 0;
        else if (playing && wasPlaying) played += delta;
        if (!playing && wasPlaying) quietSince = now;
        if (!wasPlaying && now - quietSince >= 5 * MINUTE) played = 0;
        lastSample = now;
        wasPlaying = playing;
        if (played < minutes * MINUTE) return false;
        played = 0;
        return true;
    }

    String classify(String detected, long now, boolean enabled) {
        if (!enabled) { lastGame = 0; return ""; }
        if ("Gaming".equals(detected)) lastGame = now;
        // Games often go silent between rounds. Avoid rapid mode writes.
        return lastGame != 0 && now - lastGame < 12000 ? "Gaming" : detected;
    }
}
