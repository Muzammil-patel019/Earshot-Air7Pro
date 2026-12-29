package io.github.samiifound.earshot;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Standalone JVM checks with synthetic, fragmented OPO frames. No Bluetooth required. */
public final class ProChecks {
    private static final Protocol p = new Protocol();
    private static int count;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("Failed check " + (count + 1));
        count++;
    }
    static Map<String,Object> receive(int cmd, int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte)values[i];
        Protocol.Reader parser = new Protocol.Reader();
        byte[] frame = p.build(cmd,b);
        for (int i = 0; i < frame.length - 1; i++)
            if (!parser.add(new byte[]{frame[i]},1).isEmpty()) throw new AssertionError("early");
        List<Protocol.Message> messages = parser.add(new byte[]{frame[frame.length - 1]},1);
        check(messages.size() == 1 && messages.get(0).command == cmd);
        return messages.get(0).values;
    }
    public static void main(String[] args) {
        check(Protocol.proName("realme Buds Air7 Pro"));
        check(Protocol.proName("Realme Buds Air 7 Pro"));
        check(!Protocol.proName("realme Buds Air 7"));
        check(!Protocol.proName("OnePlus Buds 4"));
        check(!Protocol.proName(null));
        check(receive(0x8103,0,18,76,6).get("productId").equals(Protocol.PRO_ID));
        check(!receive(0x8103,0,18,72,6).get("productId").equals(Protocol.PRO_ID));
        check(receive(0x8103,1,18,76,6).isEmpty());
        check(receive(0x8103,0,18,76).isEmpty());
        check(Protocol.allowed(p.askBattery(),false));
        check(Protocol.allowed(p.build(0x0103),false));
        check(!Protocol.allowed(p.ring(true),false));
        check(!Protocol.allowed(p.setGesture("right","hold",10),false));
        check(!Protocol.allowed(p.selectEqualizer(1),false));
        check(!Protocol.allowed(p.fit(true),false));
        check(Protocol.allowed(p.fit(true),true));
        check(p.fit(false)[9]==0 && p.fit(true)[9]==1);
        check(p.subscribe()[9]==p.subscribe().length-10);
        Map<String,Object> flags=receive(0x810D,0,2,29,1,38,0);
        check(Boolean.TRUE.equals(flags.get("dynamicBass")));
        check(Boolean.FALSE.equals(flags.get("findPhone")));
        check(Boolean.TRUE.equals(receive(0x0503,1,38,1).get("findPhone")));
        check(p.setSwitch("dynamicBass",true)[9]==29 && p.setSwitch("findPhone",true)[9]==38);
        check(p.setGesture("right","hold",10)[13]==10);
        check(receive(0x0204,4,1,1,2,1).get("fitResult").equals(1));
        check(receive(0x0204,4,0,1).get("fitResult").equals(2));
        check(receive(0x0204,4,3).get("fitResult").equals(3));
        check(receive(0x0204,4,1,0,2,0).get("fitResult").equals(4));
        check(receive(0x0204,2,1,1,0).containsKey("fitInterrupted"));
        check(receive(0x0204,3,1,1,32).get("ancMode").equals("ANC_SMART"));
        Battery b=(Battery) receive(0x8106,0,3,1,76,2,218,3,88).get("battery");
        check(b.left==76 && b.right==90 && b.chargingRight && b.box==88);
        int[] hz={50,250,1000,4000,8000,16000};
        check(Arrays.equals(hz,Protocol.EQ_HZ));
        byte[] eq=p.setPreset(null,"Pro",new int[]{-6,0,1,2,3,6});
        for(int i=0;i<6;i++) check(((eq[18+i*3]&255) | ((eq[19+i*3]&255)<<8))==hz[i]);
        check(eq[20]==-6 && eq[35]==6);
        check(receive(0x810F,0,2).get("eqId").equals(2));
        for (Models m : Models.values()) {
            p.model=m;
            if (m == Models.OTHER) continue;
            int id=(Integer)receive(0x8103,0,m.id,m.id>>8,m.id>>16).get("productId");
            check(Models.of(id)==m && Models.candidate(m.label));
            check(m.permits(p.setNoise("TRANSPARENCY")));
            check(m.permits(p.fit(true))==m.fit());
            check(m.permits(p.setGesture("left","double",1))==m.air());
            check(m.permits(p.setSwitch("dynamicBass",true))==m.supports("dynamicBass"));
            check(m.permits(p.spatialType(true))==m.supports("spatialAudio"));
            check(m.permits(p.selectEqualizer(2))==m.factory());
            check(m.permits(p.ring(false))==(m!=Models.WIRELESS3));
            check("ANC_MAX".equals(m.noise(m.modeCode("ANC_MAX"),0)));
            check("TRANSPARENCY".equals(m.altNoise()?m.noise(0,1):m.noise(2,0)));
            check(!Models.OTHER.permits(p.setNoise("OFF")));
            check(!Models.OTHER.permits(p.spatialType(true)));
        }
        check(!Models.candidate("Wireless earbuds"));
        check(Models.of(0x123456)==Models.OTHER && Models.of(null)==Models.OTHER);
        check(!Models.OTHER.permits(p.setSwitch("gameMode",true)));
        check(!Models.OTHER.permits(p.deviceAction("123456ABCDEF",2)));
        check(Models.WIRELESS3.modeCode("ANC_SMART")==8);
        check(Models.ONEPLUS4.modeCode("ANC_SMART")==128);
        System.out.println(count+" protocol checks passed");
    }
}
