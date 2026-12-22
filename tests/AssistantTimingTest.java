package com.kaiserdev.geminitrigger;

import com.kaiserdev.geminitrigger.drivers.*;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import static com.kaiserdev.geminitrigger.AssistantTiming.Field.*;
import static com.kaiserdev.geminitrigger.AssistantTiming.Preset.*;

public final class AssistantTimingTest {
    private static int tests;
    private static void check(boolean ok,String what) {
        tests++;
        if (!ok) throw new AssertionError(what);
    }
    private static EffectiveDriverConfig cfg(OemInterceptionDriver d) {
        return EffectiveDriverConfig.fromDefaultsOnly(d.getDriverId(),d.getDefaultProfileSection());
    }
    private static boolean retry(int delay, long age, boolean locked, boolean changed) {
        PowerVoiceRetry r = new PowerVoiceRetry();
        r.prepare(1,100L);
        check(r.begin(1,101L,locked,delay),"power session");
        r.rememberWindow(4);
        boolean sent = r.consume(age,changed ? 5 : 4,locked,true,"vis_session_started",false);
        check(!r.consume(age,4,locked,true,"vis_session_started",false),"no duplicate");
        return sent;
    }

    public static void main(String[] args) throws Exception {
        for (OemInterceptionDriver d : new OemInterceptionDriver[]{
                new OriginOsVivoDriver(),new OriginOsIqooDriver(),new ColorOsOplusDriver(),new GenericAndroidDriver()}) {
            EffectiveDriverConfig cfg = cfg(d);
            AssistantTiming auto = AssistantTiming.defaults(cfg);
            check(!auto.manual && auto.encode().isEmpty(),"safe default");
            check(auto.settle(40,true,true)==40 && auto.settle(85,true,false)==85
                    && auto.settle(37,false,false)==37,"OEM times preserved");
            check(auto.microphone(false)==cfg.micWaitMs && auto.microphone(true)==1000,"auto mic");
            check(auto.debounce()==cfg.assistantDebounceMs && auto.retryDelay()==1150,"auto gates");
            AssistantTiming manual = auto.with(OPEN,117).with(LOCKED,133).with(JOVI,62)
                    .with(DEBOUNCE,1500).with(MIC,1750).with(RETRY,1870);
            AssistantTiming copy = AssistantTiming.decode(cfg,manual.encode());
            check(copy.manual && copy.encode().equals(manual.encode()),"stored snapshot");
            check(copy.settle(15,false,false)==117 && copy.settle(85,true,false)==133,"power");
            check(copy.settle(40,true,true)==(copy.origin?62:133),"Jovi only on OriginOS");
            check(copy.retryDelay()==1870 && copy.debounce()==1500 && copy.microphone(true)==1750
                    && copy.microphone(false)==1750,"extra settings");
            for (AssistantTiming.Field f : AssistantTiming.Field.values()) {
                check(manual.with(f,Integer.MIN_VALUE).get(f)==(f==LOCKED && !manual.origin ? OPEN.min : f.min), "min "+f);
                check(manual.with(f,Integer.MAX_VALUE).get(f)==f.max,"max "+f);
                check(manual.get(f)==copy.get(f),"immutable "+f);
            }
            check(!AssistantTiming.preset(cfg,AUTO).manual,"reset");
            check(AssistantTiming.preset(cfg,STABLE).get(OPEN)>AssistantTiming.preset(cfg,QUICK).get(OPEN),"presets");
            AssistantTiming classic=AssistantTiming.preset(cfg,CLASSIC);
            if(auto.origin) check(classic.settle(40,true,true)==85 && classic.retryDelay()==0
                    && classic.get(OPEN)==30,"classic");
            else check(!classic.manual,"no vivo-specific preset elsewhere");
            for (String bad : new String[]{null,"","true","1,,10","1,0,foo,4,5,6,7","2,1,2,3,4,5,6","1,99999999999999,2,3,4,5,6"}) {
                check(!AssistantTiming.decode(cfg,bad).manual,"bad data");
            }
        }
        check(!retry(0,1150,false,false),"disabled");
        check(!retry(800,799,false,false) && retry(800,800,false,false),"min boundary");
        check(!retry(2000,1999,true,false) && retry(2000,2000,true,false)
                && !retry(2000,2551,true,false),"max boundary");
        check(!retry(900,920,false,true),"changed focus");
        System.out.println("PASS "+tests+" local timing checks");
    }
}
