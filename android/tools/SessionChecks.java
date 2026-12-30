package io.github.samiifound.earshot;

public class SessionChecks {
    public static void main(String[] args) {
        ListeningSession s = new ListeningSession();
        long start = 500000;
        s.timer(start,5);
        assert s.remaining(start) == 300000;
        assert s.fade(start+250000) == 0;
        assert s.fade(start+280000) == 10;
        assert s.fade(start+299500) == 30;
        assert !s.expire(start+299999);
        assert s.expire(start+300000);
        assert !s.expire(start+300001);
        s.timer(start,5);
        assert !s.expire(start+400000) && !s.armed();
        s.timer(start,30);
        s.timer(start+1000,0);
        assert !s.armed();
        for (int i=0; i<180; i++) assert !s.breakDue(start+i*10000,true,30);
        assert s.breakDue(start+1800000,true,30);
        assert !s.breakDue(start+1810000,true,30);
        s.resetBreak();
        assert !s.breakDue(start,true,1);
        assert !s.breakDue(start+30000,true,1);
        assert !s.breakDue(start+40000,false,1);
        for (int i=5;i<=35;i++) assert !s.breakDue(start+i*10000,false,1);
        assert !s.breakDue(start+360000,true,1);
        assert !s.breakDue(start+390000,true,1);
        assert !s.breakDue(start+950000,true,1);
        assert s.classify("Gaming",start,true).equals("Gaming");
        assert s.classify("",start+8000,true).equals("Gaming");
        assert s.classify("Music",start+12000,true).equals("Music");
        assert s.classify("Gaming",start,false).isEmpty();
        assert ListeningSession.preset("") == null;
        for (String kind : new String[]{"Gaming","Movies","Podcast","Music"}) {
            float[] curve = ListeningSession.preset(kind);
            assert curve.length == 10;
            for (float db : curve) assert Math.abs(db)<=6;
        }
        s.timer(start,15);
        s.reset();
        assert !s.armed() && s.category.isEmpty();
        System.out.println("Timer, fade, expiry, device reset, listening breaks and temporary profiles passed");
    }
}
