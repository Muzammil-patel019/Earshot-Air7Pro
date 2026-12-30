package io.github.samiifound.earshot;

/** Count stability from completed discovery. A quiet handshake is not proof of stability. */
final class RecoveryPolicy {
    static int delayMs(int drops) {
        return drops >= 2 ? 700 : drops == 1 ? 400 : 120;
    }

    static boolean stable(long completedAt, long now) {
        return completedAt != 0 && now - completedAt >= 20_000_000_000L;
    }

    static int dropsAfterClose(int previous, boolean stable, boolean failed, boolean verified) {
        if (stable) return 0;
        return previous + (failed && verified ? 1 : 0);
    }
}
