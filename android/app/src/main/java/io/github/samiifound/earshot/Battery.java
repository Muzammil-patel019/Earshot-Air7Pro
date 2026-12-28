package io.github.samiifound.earshot;

/** Battery levels in percent, or null where the buds haven't reported one. */
final class Battery {
    static final int LOW = 20;
    static final int EMPTY = 5;

    Integer left;
    Integer right;
    Integer box; // the charging case
    boolean chargingLeft;
    boolean chargingRight;
    boolean chargingBox;

    /** The lower of the two earbuds, or null if neither is known. */
    Integer lowest() {
        if (left == null) return right;
        if (right == null) return left;
        return Math.min(left, right);
    }

    /** False when a lost connection has a plain reason: the buds are in the case, or empty. */
    boolean isBeingWorn() {
        if (left == null && right == null) return true; // nothing reported, so nothing to rule out
        int best = -1;
        if (left != null && !chargingLeft) best = left;
        if (right != null && !chargingRight) best = Math.max(best, right);
        return best > EMPTY;
    }
}
