package io.github.samiifound.earshot;

/** Android DSP itself is device-dependent. Check the curves without opening an audio session. */
public final class SoundChecks {
    public static void main(String[] args) {
        int[] hz = Equalizer.TRIM_HZ;
        float[] gaming = {-3,-2,-1,0,0,1,3,2,1,0};
        assert Equalizer.POINTS_HZ.length == 6 && hz.length == 10;
        assert Equalizer.HEARING_HZ.length == 6;
        for (int i=0; i<hz.length; i++)
            assert Equalizer.gainAt(hz, gaming, hz[i]) == gaming[i];
        assert Equalizer.gainAt(hz, gaming, 20) == -3;
        assert Equalizer.gainAt(hz, gaming, 20000) == 0;
        assert Math.abs(Equalizer.gainAt(hz, gaming, (float)Math.sqrt(1000*2000))-2) < .001;
        System.out.println("Phone EQ interpolation and hardware band counts passed");
    }
}
