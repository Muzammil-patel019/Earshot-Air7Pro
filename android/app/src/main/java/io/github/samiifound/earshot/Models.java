package io.github.samiifound.earshot;

import java.util.Locale;

/** Control profiles identified by the product reply. Names alone never enable writes. */
enum Models {
    AIR7_PRO(0x064C12, "realme Buds Air 7 Pro"),
    AIR7(0x064812, "realme Buds Air 7"),
    AIR8(0x066812, "realme Buds Air 8"),
    WIRELESS5(0x051412, "realme Buds Wireless 5 ANC"),
    WIRELESS3(0x200005, "realme Buds Wireless 3"),
    ONEPLUS4(0x065414, "OnePlus Buds 4"),
    ENCO3(0x065C10, "OPPO Enco Air3 Pro"),
    OTHER(-1, "Bluetooth audio");

    final int id;
    final String label;
    Models(int id, String label) { this.id=id; this.label=label; }
    static Models of(Integer id) {
        if (id != null) for (Models m : values()) if (m.id == id) return m;
        return OTHER;
    }

    static String compact(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
    static boolean candidate(String name) {
        String s=compact(name);
        for (Models m : values()) if (m != OTHER && s.startsWith(compact(m.label))) return true;
        return Protocol.proName(name) || s.startsWith("realmebuds") || s.startsWith("oppoenco")
                || s.startsWith("oneplusbuds") || s.startsWith("oneplusnordbuds");
    }

    boolean air() { return this==AIR7_PRO || this==AIR7 || this==AIR8; }
    boolean altNoise() { return this==ONEPLUS4 || this==ENCO3; }
    boolean fit() { return air() || this==WIRELESS5 || this==ONEPLUS4; }
    int firstCustom() { return this == ONEPLUS4 ? 3 : 4; }
    boolean customEq() { return air() || this == ONEPLUS4; }
    int hz(int index) {
        return index == 0 && (this == AIR8 || this == ONEPLUS4) ? 62 : Protocol.EQ_HZ[index];
    }
    boolean bassLevel() { return this == WIRELESS3 || this == ONEPLUS4; }
    boolean factory() { return customEq() || this==WIRELESS3 || this==WIRELESS5; }
    int modeCode(String mode) {
        if (this==OTHER) throw new IllegalStateException();
        if (altNoise()) {
            switch(mode) {
                case "OFF": return 1;
                case "TRANSPARENCY": return 4;
                case "ANC_SMART": return 128;
                case "ANC_MILD": return 64;
                case "ANC_MODERATE": return 32;
                case "ANC_MAX": return 16;
                default: throw new IllegalArgumentException(mode);
            }
        }
        if (this==WIRELESS3 && mode.startsWith("ANC_")) return 8;
        return Protocol.keyOf(Protocol.MODES,mode);
    }

    String noise(int lo,int hi) {
        if (!altNoise()) return Protocol.MODES.get(lo);
        if (lo==0 && hi==1) return "TRANSPARENCY";
        if (lo==8 && hi==0) return "OFF";
        if (hi==0 && lo>=16) for (String key:Protocol.MODES.values())
            if (modeCode(key)==lo) return key;
        return null;
    }

    boolean supports(String key) {
        if (this==OTHER) return false;
        switch(key) {
            case "gameMode": return true;
            case "dualEnabled": return this!=WIRELESS3;
            case "autoAnswer": case "windNoise": case "findPhone": return air() || this==WIRELESS5;
            case "dynamicBass": return bassLevel() || this==AIR7_PRO || this==AIR7 || this==WIRELESS5;
            case "voiceEnhancement": case "volumeEnhancer":
                return this==AIR7_PRO || this==AIR7 || this==WIRELESS5;
            case "spatialAudio": return this!=ENCO3;
            case "hiRes": case "inEar": return air() || this==ONEPLUS4;
            default: return false;
        }
    }

    boolean permits(byte[] frame) {
        if (!Protocol.allowed(frame,this!=OTHER)) return false;
        if (frame[5]!=4) return true;
        int op=frame[4]&255;
        switch(op) {
            case 0: return this!=WIRELESS3;
            case 1: return air();
            case 3: return frame.length>=11 && supports(Protocol.SWITCHES.getOrDefault(frame[9]&255,""));
            case 4: return frame.length>=12 && (frame[9]==1 || air());
            case 5: return fit();
            case 6: return factory() && frame.length == 10 && (frame[9]&255) <= (this == ONEPLUS4 ? 2 : 3);
            case 7: return this!=AIR7_PRO && supports("volumeEnhancer");
            case 11: return supports("dualEnabled");
            case 24: return customEq() && frame.length>=14 && (frame[12]&255)>=firstCustom();
            case 27: return bassLevel() && frame.length==12 && frame[9]==-5 && frame[10]==5 && Math.abs(frame[11])<=5;
            case 30: return frame.length==10 && supports("spatialAudio");
            default: return false;
        }
    }
}
