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
    static void checkCatalog() {
        AudioCatalog.Pair pro = new AudioCatalog.Pair(1, "AA", "realme Buds Air7 Pro", "My earbuds");
        AudioCatalog.Pair iqoo = new AudioCatalog.Pair(2, "BB", "iQOO TWS 1e", null);
        List<AudioCatalog.Pair> paired = Arrays.asList(pro, iqoo);
        AudioCatalog.Route first = new AudioCatalog.Route(7, "bb", "Headphones");
        AudioCatalog.Route second = new AudioCatalog.Route(8, null, "MY EARBUDS");
        check(AudioCatalog.match(first, paired) == iqoo);
        check(AudioCatalog.match(second, paired) == pro);
        check(AudioCatalog.match(new AudioCatalog.Route(9, "CC", pro.name), paired) == null);
        AudioCatalog.Pair duplicate = new AudioCatalog.Pair(3, "DD", "My earbuds", null);
        check(AudioCatalog.match(second, Arrays.asList(duplicate,pro)) == null);
        check(AudioCatalog.match(new AudioCatalog.Route(9, null, ""), paired) == null);
        check(AudioCatalog.select(Arrays.asList(first, second), paired, "AA", 7) == 8);
        check(AudioCatalog.select(Arrays.asList(second, first), paired, "BB", 8) == 7);
        check(AudioCatalog.select(Arrays.asList(second, first), paired, null, 7) == 7);
        AudioCatalog.Route renamed = new AudioCatalog.Route(12, "AA", "My realme Buds Air7 Pro");
        check(AudioCatalog.finishKey(second, paired).equals(AudioCatalog.finishKey(renamed, paired)));
        check(!AudioCatalog.finishKey(first, paired).equals(AudioCatalog.finishKey(renamed, paired)));
        check(!AudioCatalog.finishKey(new AudioCatalog.Route(13, "DD", renamed.name), paired)
                .equals(AudioCatalog.finishKey(renamed, paired)));
        check(AudioCatalog.finishKey(second, Arrays.asList(duplicate, pro)).startsWith("finish.name."));
        List<AudioCatalog.Route> routes = Arrays.asList(first, renamed);
        check(AudioCatalog.select(routes, paired, null, -1) == 12);
        check(AudioCatalog.select(routes, paired, "CC", 7) == 7);
        check(AudioCatalog.select(routes, paired, "AA", 8) == 12);
        check(AudioCatalog.select(java.util.Collections.emptyList(), paired, "AA", 12) == -1);
        check(AudioCatalog.looksLikeAudio(iqoo.name));
        check(AudioCatalog.looksLikeAudio("realme Buds T310"));
        check(AudioCatalog.looksLikeAudio("realme TechLife Studio H1"));
        check(AudioCatalog.looksLikeAudio("realme Pocket Bluetooth Speaker"));
        check(!AudioCatalog.looksLikeAudio("realme GT"));
        check(AudioCatalog.watch("realme Watch 5"));
        check(AudioCatalog.watch("realme Band 2"));
        check(!AudioCatalog.watch("realme Buds Wireless 5 ANC"));
        check(AudioCatalog.kind("realme Buds Wireless 3").equals("neckband"));
        check(AudioCatalog.kind(renamed.name).equals("air7pro"));
        check(AudioCatalog.kind("iQOO TWS 1e").equals("buds"));
    }
    public static void main(String[] args) {
        checkCatalog();
        String versions = "\0\3" + "1,2,1.1.0.85,2,2,1.1.0.86,3,2,1.0.1,1,1,other\0";
        Map<?, ?> firmware = (Map<?, ?>) receive(Protocol.FIRMWARE, versions.chars().toArray()).get("firmware");
        check("1.1.0.85".equals(firmware.get("left")));
        check("1.1.0.86".equals(firmware.get("right")));
        check("1.0.1".equals(firmware.get("case")));
        check(((Map<?, ?>) receive(Protocol.FIRMWARE, 0, 0).get("firmware")).isEmpty());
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
        p.model = Models.AIR7_PRO;
        byte[] eq=p.setPreset(4,"Pro",new int[]{-6,0,1,2,3,6},true);
        for(int i=0;i<6;i++) check(((eq[18+i*3]&255) | ((eq[19+i*3]&255)<<8))==hz[i]);
        check(eq[20]==-6 && eq[35]==6);
        check(receive(0x810F,0,2).get("eqId").equals(2));
        check(eq[9] == 1 && eq[12] == 4 && p.deletePreset(4)[9] == 3);
        check(!Models.AIR7_PRO.permits(p.deletePreset(0)));
        check(!Models.ONEPLUS4.permits(p.selectEqualizer(3)));
        check(p.setSwitch("volumeEnhancer",true)[9]==9);
        Map<String,Object> partial = receive(0x810d,0,3,4,0,9,1,29,2);
        byte[] retry = p.askRemainingFeatures(partial);
        check(retry[9] == 8 && retry.length == 18);
        for (int i = 10; i < retry.length; i++) check(retry[i] != 4 && retry[i] != 9);
        Map<String,Object> all = receive(0x810d,0,10,4,0,6,1,8,1,9,0,17,1,24,0,26,0,27,1,29,0,38,1);
        check(all.size() == 10 && p.askRemainingFeatures(all)[9] == 0);
        for (String key : all.keySet()) {
            check(p.model.permits(p.setSwitch(key, true)));
            check(p.model.permits(p.setSwitch(key, false)));
        }
        check(Arrays.equals(Arrays.copyOfRange(p.askGestures(),9,12), Protocol.bytes(2,1,2)));
        check(p.subscribe()[9] == 12);
        check(receive(0x0204,0xf1,2,1,3,6,0).get("touchAction").equals(6));
        check(receive(0x0204,0xf2).containsKey("refreshGestures"));
        check(receive(0x0204,6,1).containsKey("refreshDevices"));
        check(receive(0x0512,0).containsKey("devices"));
        check(receive(0x0504,0,3).get("eqId").equals(3));
        check(receive(0x0504,2).get("eqId").equals(2));
        check(receive(0x0506,0).containsKey("eqPresets"));
        check(!receive(0x8122,0,1,1,250,6,4,2,65).containsKey("eqPresets"));
        check(receive(0x8124,0,-5,5,-3).get("bassLevel").equals(-3));
        check(receive(0x0508,-5,5,5).get("bassLevel").equals(5));
        check(receive(0x0508,-5,5,6).isEmpty());
        check(receive(0x8106,1,1,1,66).isEmpty());
        check(receive(0x8106,0,2,1,66).isEmpty());
        Map<String,Object> wear=receive(0x8109,0,2,1,3,2,0);
        check(Boolean.TRUE.equals(wear.get("wornLeft")) && Boolean.FALSE.equals(wear.get("wornRight")));
        check(Boolean.TRUE.equals(wear.get("worn")));
        check(!receive(0x8109,0,1,1,0).containsKey("worn"));
        check(!receive(0x8109,0,2,1,0,2,7).containsKey("worn"));
        check(Boolean.FALSE.equals(receive(0x8109,0,2,1,0,2,0).get("worn")));
        check(Boolean.TRUE.equals(receive(0x0204,2,1,2,3).get("wornRight")));
        // Five presets span the high bit of the frame length.
        byte[] list = new byte[2 + 5 * (eq.length-9)];
        list[1] = 5;
        for (int i=0; i<5; i++) {
            int start = 2 + i*(eq.length-9);
            System.arraycopy(eq,9,list,start,eq.length-9);
            list[start] = (byte)(i==0 ? 1 : 0);
            list[start+3] = (byte)(4+i);
        }
        byte[] longFrame = p.build(Protocol.EQ_PRESETS, list);
        check((longFrame[1]&255)>127);
        Protocol.Reader reader = new Protocol.Reader();
        check(reader.add(longFrame,11).isEmpty());
        byte[] tail = Arrays.copyOfRange(longFrame,11,longFrame.length);
        Protocol.Message msg = reader.add(tail,tail.length).get(0);
        List<?> decoded = (List<?>)msg.values.get("eqPresets");
        check(decoded.size()==5 && ((Protocol.Preset)decoded.get(4)).id==8);
        check(((Protocol.Preset)decoded.get(0)).compatible(Models.AIR7_PRO));
        check(!((Protocol.Preset)decoded.get(0)).compatible(Models.AIR8));
        check(msg.matches(Protocol.EQ_PRESETS,longFrame[6]&255));
        check(!msg.matches(Protocol.EQ_PRESETS,(longFrame[6]+1)&255));
        check(!msg.matches(Protocol.EQ,longFrame[6]&255));
        byte[] legacy = new byte[longFrame.length+1];
        System.arraycopy(longFrame,0,legacy,0,2);
        legacy[2]=1;
        System.arraycopy(longFrame,2,legacy,3,longFrame.length-2);
        check(reader.add(legacy,legacy.length).get(0).values.containsKey("eqPresets"));
        // Literal frame fixtures so encoder and parser cannot mask each other's errors.
        byte[] stream = Protocol.bytes(4,0xaa,255,0,0,0,0,0,1,0,
            0xaa,11,0,0,3,129,9,4,0,0,18,76,6, 0xaa,9,0,0,15,129,255,2,0,0,3);
        List<Protocol.Message> batch=reader.add(stream,stream.length);
        check(batch.size()==2 && batch.get(0).values.get("productId").equals(Protocol.PRO_ID));
        check(!batch.get(1).matches(Protocol.EQ,255));
        boolean reserved=false;
        for(int i=0;i<600;i++) reserved |= (p.hello()[6]&255)>250;
        check(!reserved);
        for (Models m : Models.values()) {
            p.model=m;
            if (m == Models.OTHER) continue;
            int id=(Integer)receive(0x8103,0,m.id,m.id>>8,m.id>>16).get("productId");
            check(Models.of(id)==m && Models.candidate(m.label));
            check(m.permits(p.setNoise("TRANSPARENCY")));
            check(m.permits(p.fit(true))==m.fit());
            check(m.permits(p.setBassLevel(2))==m.bassLevel());
            check(m.permits(p.deletePreset(4))==m.customEq());
            byte[] request = p.askFeatures();
            for (int i=10;i<request.length;i++) check(m.supports(Protocol.SWITCHES.get(request[i]&255)));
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
