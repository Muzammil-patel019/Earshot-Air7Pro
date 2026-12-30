package io.github.samiifound.earshot;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashMap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class BetaTest {
    private static final String NIGHT="{\"name\":\"Night\",\"start\":1320,\"end\":360,\"noise\":\"OFF\",\"trim\":[0,0,1,2,0,0,0,0,0,0]}";

    @Test public void overnightWindow() throws Exception {
        DailyProfile night=new DailyProfile(NIGHT);
        assertTrue(night.includes(1320));
        assertTrue(night.includes(359));
        assertFalse(night.includes(360));
        assertFalse(night.includes(1319));
        try { new DailyProfile(NIGHT.replace("1,2","1,20")); fail(); }
        catch (org.json.JSONException expected) {}
    }

    @Test public void portableRoundtripAndTamperCheck() throws Exception {
        EarshotApp app=(EarshotApp)RuntimeEnvironment.getApplication();
        SharedPreferences pref=app.getSharedPreferences("betaTest",Context.MODE_PRIVATE);
        String device="finish.device.AA:00:11:22:33:44.";
        pref.edit().putString(device+"daily_0",NIGHT).putString(device+"battery_history","123,55,43,88")
            .putString(device+"phone_trim","[0,1,0,2,0,0,0,0,0,0]").putBoolean("waveMotion",true)
            .putFloat(device+"drain_left_off",9.4f).putInt(device+"alert_level",20)
            .putString("sync","private-token").apply();
        String file=PortableBackup.encode(pref.getAll(),app.backupListening());
        assertFalse(file.contains("private-token"));
        pref.edit().clear().apply();
        PortableBackup data=new PortableBackup(file);
        SharedPreferences.Editor edit=pref.edit();
        data.apply(edit);
        edit.apply();
        assertEquals(NIGHT,pref.getString(device+"daily_0",""));
        assertEquals(9.4f,pref.getFloat(device+"drain_left_off",0),.001f);
        assertEquals(20,pref.getInt(device+"alert_level",0));
        assertTrue(pref.getBoolean("waveMotion",false));
        try { new PortableBackup(file.replace("Night","Changed")); fail(); }
        catch(org.json.JSONException expected) {}
    }

    @Test public void separateDrainAndChargeWindows() {
        HashMap<String,Float> map=new HashMap<>();
        TimeLeft time=new TimeLeft(new TimeLeft.Store(){
            public float load(String key,float fallback){ return map.getOrDefault(key,fallback); }
            public void save(String key,float value){ map.put(key,value); }
        });
        Battery b=new Battery();
        b.left=b.right=100;
        time.update(true,b,"OFF",0);
        b.left=80; b.right=90;
        Integer[] result=time.update(true,b,"OFF",3600000);
        assertEquals(240,(int)result[0]); assertEquals(540,(int)result[1]);
        b.chargingLeft=true;
        time.update(true,b,"OFF",3600001);
        assertNull(time.charge[0]);
        b.left=90;
        result=time.update(true,b,"OFF",3900001);
        assertEquals(5,(int)time.charge[0]); assertNull(result[0]); assertNotNull(result[1]);
        time.update(false,b,"OFF",4000000);
        assertNull(time.charge[0]);
    }

    @Test public void additionalScenesStayBounded() {
        for(int id=4;id<=5;id++) {
            short[] samples=new short[24000];
            new AmbientNoise(id).fill(samples);
            long energy=0;
            for (short v:samples) { assertTrue(Math.abs(v)<=2100); energy+=v*v; }
            assertTrue(energy>1000000);
        }
    }
}
