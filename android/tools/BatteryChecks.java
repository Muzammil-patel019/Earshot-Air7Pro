package io.github.samiifound.earshot;

public final class BatteryChecks {
    public static void main(String[] args) {
        long step = BatteryHistory.SLOT, t = step * 100;
        Battery b = new Battery();
        BatteryHistory h = new BatteryHistory("broken;12,3,7,8;" + t + ",3,101,8;" + t + ",3,a,8",t);
        assert h.encode(t).isEmpty();
        b.left = 0;
        h.record(t,b);
        assert h.encode(t).equals(t + ",0,-1,-1");
        b.left = 72;
        b.right = 90;
        h.record(t+1,b);
        assert h.encode(t+1).equals((t+1) + ",72,90,-1");
        for (int i=1;i<=120;i++) h.record(t + i*step,b);
        String full = h.encode(t+120*step);
        assert full.split(";").length == 96;
        assert new BatteryHistory(full,t+120*step).encode(t+120*step).equals(full);
        assert h.encode(t+216*step).isEmpty();
        assert !BatteryHistory.armReady(false,b);
        b.chargingLeft = true;
        assert BatteryHistory.armReady(false,b);
        b.right = null;
        assert BatteryHistory.armReady(true,b);
        b.left = 90; b.right = 95;
        assert !BatteryHistory.armReady(true,b);
        assert !BatteryHistory.armReady(false,b);
        b.box = 15;
        assert BatteryHistory.caseLow(false,b);
        b.chargingBox = true;
        assert !BatteryHistory.caseLow(false,b);
        b.box = 24;
        assert BatteryHistory.caseLow(true,b);
        b.box = 25;
        assert !BatteryHistory.caseLow(true,b);
        System.out.println("Battery retention, restart, malformed data, missing levels, case and charging thresholds passed");
    }
}
