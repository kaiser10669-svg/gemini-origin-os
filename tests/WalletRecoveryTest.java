package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.WalletRecovery.*;
import com.kaiserdev.geminitrigger.drivers.ColorOsOplusDriver;
import java.util.Arrays;

public final class WalletRecoveryTest {
    static final String APP = "com.kaiserdev.geminitrigger";
    static final String NAME = "com.heytap.tas";
    static final int UID = 1011223;
    static int checks;
    static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("case " + checks);
    }
    static class Fake implements Shell {
        State state;
        boolean reject, deny, profileMismatch, stayDisabled, switchUser, silentInstall;
        int installs, enables, users;
        Fake(State state) { this.state = state; }
        public String run(String cmd) {
            if (cmd.equals("am get-current-user")) return switchUser && ++users > 2 ? "0" : "10";
            if (cmd.equals("cmd package list packages -U --user 10 " + APP))
                return "package:" + APP + " uid:" + (profileMismatch ? 11223 : UID);
            if (cmd.startsWith("cmd package list packages -s --user 10 ")) {
                if (deny) return null;
                if (!cmd.endsWith(" " + NAME) || state == State.ABSENT) return "package:"+ NAME + ".other";
                boolean match = cmd.contains(" -u ") || (cmd.contains(" -e ") ? state == State.ENABLED
                        : cmd.contains(" -d ") ? state == State.DISABLED : state != State.REMOVED);
                return match ? "package:" + NAME : "";
            }
            if (cmd.equals("cmd package install-existing --user 10 " + NAME)) {
                installs++;
                if (reject) return null;
                if (!silentInstall) state = State.DISABLED;
                return "Success";
            }
            if (cmd.equals("pm enable --user 10 " + NAME)) {
                enables++;
                if (reject) return null;
                if (!stayDisabled) state = State.ENABLED;
                return "Success";
            }
            throw new AssertionError("unexpected command " + cmd);
        }

        Result restore() { return repair(this, new String[]{NAME,"com.finshell.wallet"},APP,UID); }
    }

    public static void main(String[] args) {
        check(Arrays.asList(new ColorOsOplusDriver().getWalletPackagesToUnfreeze()).contains(NAME));
        check(warning(State.DISABLED,true) && warning(State.REMOVED,true));
        check(warning(State.ABSENT,true) && !warning(State.ABSENT,false));
        check(!warning(State.NOT_APPLICABLE,false) && !warning(State.ENABLED,true));
        check(combine(State.ABSENT, State.ENABLED)==State.ENABLED);
        check(combine(State.ENABLED, State.REMOVED)==State.REMOVED);
        check(combine(State.DISABLED, State.ENABLED)==State.DISABLED);
        Fake f = new Fake(State.ABSENT);
        check(f.restore()==Result.NO_COPY && f.installs==0 && f.enables==0);
        f = new Fake(State.ENABLED);
        check(f.restore()==Result.ALREADY_ENABLED && f.installs==0 && f.enables==0);
        f = new Fake(State.DISABLED);
        check(f.restore()==Result.RESTORED && f.enables==1 && f.installs==0);
        f = new Fake(State.REMOVED);
        check(f.restore()==Result.RESTORED && f.enables==1 && f.installs==1);
        check(f.restore()==Result.ALREADY_ENABLED && f.enables==1 && f.installs==1);
        f = new Fake(State.REMOVED); f.silentInstall = true;
        check(f.restore()==Result.FAILED && f.installs==1 && f.enables==0);
        f = new Fake(State.DISABLED); f.stayDisabled = true;
        check(f.restore()==Result.FAILED && f.enables==1);
        f = new Fake(State.REMOVED); f.reject = true;
        check(f.restore()==Result.FAILED && f.enables==0);
        f = new Fake(State.DISABLED); f.reject = true;
        check(f.restore()==Result.FAILED);
        f = new Fake(State.REMOVED); f.deny = true;
        check(f.restore()==Result.FAILED && f.installs==0 && f.enables==0);
        f = new Fake(State.REMOVED); f.profileMismatch = true;
        check(f.restore()==Result.FAILED && f.installs==0 && f.enables==0);
        f = new Fake(State.REMOVED); f.switchUser = true;
        check(f.restore()==Result.FAILED && f.installs==0 && f.enables==0);
        f = new Fake(State.REMOVED);
        check(repair(f,new String[]{"invalid input"},APP,UID)==Result.FAILED && f.installs==0);
        System.out.println(checks + " wallet checks passed");
    }
}
