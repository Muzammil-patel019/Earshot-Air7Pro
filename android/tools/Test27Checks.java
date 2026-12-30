package io.github.samiifound.earshot;

public class Test27Checks {
    public static void main(String[] args) {
        for (int scene = 1; scene <= 3; scene++) {
            AmbientNoise noise = new AmbientNoise(scene);
            short[] buffer = new short[240];
            long energy = 0, sum = 0;
            for (int i = 0; i < 1000; i++) {
                noise.fill(buffer);
                if (i == 0) assert buffer[0] == 0;
                for (int sample : buffer) {
                    assert Math.abs(sample) <= 2100;
                    energy += sample * sample;
                    sum += sample;
                }
            }
            assert energy > 100000000;
            assert Math.abs(sum / 240000.0) < 50;
        }
        assert !RecoveryPolicy.stable(0, 60000000000L);
        assert !RecoveryPolicy.stable(12000000000L, 31000000000L);
        assert RecoveryPolicy.stable(12000000000L, 32000000000L);
        assert RecoveryPolicy.dropsAfterClose(2,false,true,true) == 3;
        assert RecoveryPolicy.dropsAfterClose(2,false,false,true) == 2;
        assert RecoveryPolicy.dropsAfterClose(1,false,true,false) == 1;
        assert RecoveryPolicy.dropsAfterClose(2,true,true,true) == 0;
        assert RecoveryPolicy.delayMs(0) < RecoveryPolicy.delayMs(1);
        assert RecoveryPolicy.delayMs(1) < RecoveryPolicy.delayMs(2);
        System.out.println("Ambient levels, fades and recovery thresholds passed");
    }
}
