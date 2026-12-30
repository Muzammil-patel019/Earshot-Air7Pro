package io.github.samiifound.earshot;

/** One independent sample window per component. The store scopes data to the selected pair. */
final class TimeLeft {
    static final float RATED_NOISE_CONTROL = 100 / 6.5f;
    static final float RATED_OFF = 100 / 12f;
    interface Store {
        float load(String key, float fallback);
        void save(String key, float value);
    }
    private final Store store;
    final Integer[] charge = new Integer[3];
    final Integer[] change = new Integer[2];
    final float[] rates = new float[2];
    private final String[] names = {"left","right","case"};
    private final String[] keys = new String[3];
    private final long[] start = new long[3];
    private final int[] initial = new int[3], last = new int[3];

    TimeLeft(Store store) { this.store = store; }

    void reset() {
        java.util.Arrays.fill(keys, null);
        java.util.Arrays.fill(charge, null);
        java.util.Arrays.fill(change, null);
        java.util.Arrays.fill(rates, 0);
    }

    Integer[] update(boolean connected, Battery b, String mode, long now) {
        Integer[] life = new Integer[2];
        if (!connected) { reset(); return life; }
        Integer[] levels = {b.left,b.right,b.box};
        boolean[] charging = {b.chargingLeft,b.chargingRight,b.chargingBox};
        for (int i=0; i<3; i++) {
            charge[i] = null;
            if (i<2) { change[i]=null; rates[i]=0; }
            if (levels[i]==null || (i==2 && !charging[i])) { keys[i]=null; continue; }
            int level = levels[i];
            boolean up = charging[i];
            String key = names[i] + (up ? "_charge" : "OFF".equals(mode) ? "_off" : "_noise_control");
            if (!key.equals(keys[i]) || now<start[i] || (up ? level<last[i] : level>last[i])) {
                keys[i]=key;
                start[i]=now;
                initial[i]=level;
            }
            last[i]=level;
            int points = Math.abs(initial[i]-level);
            float hours=(now-start[i])/3600000f;
            float learned=store.load(key,0);
            if (points >= (up?5:10) && hours >= (up?1f/30:.25f)) {
                float sample=points/hours;
                if (sample >= (up?8:4) && sample <= (up?400:35)) {
                    learned=learned==0 ? sample : .7f*learned+.3f*sample;
                    store.save(key,learned);
                    float n=store.load(key+"_count",0);
                    if (n<3) store.save(key+"_base",(store.load(key+"_base",0)*n+sample)/(n+1));
                    store.save(key+"_count",n+1);
                }
                start[i]=now;
                initial[i]=level;
            }
            if (up) {
                if (level==100) charge[i]=0;
                else if (learned>0) charge[i]=Math.max(1,Math.round((100-level)*60/learned));
            } else {
                rates[i]=learned;
                float rate=learned>0 ? learned : ("OFF".equals(mode)?RATED_OFF:RATED_NOISE_CONTROL);
                life[i]=Math.round(level*60/rate);
                if (learned>0 && store.load(key+"_count",0)>=6)
                    change[i]=Math.round(100*(store.load(key+"_base",learned)/learned-1));
            }
        }
        return life;
    }
}
