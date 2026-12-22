package com.kaiserdev.geminitrigger;

import java.util.ArrayList;
import java.util.List;

/** Only firmware packages selected by the bundled driver. Never install an APK from a URL. */
final class WalletRecovery {
    enum State { NOT_APPLICABLE, UNKNOWN, ABSENT, REMOVED, DISABLED, ENABLED }
    enum Result { NO_COPY, FAILED, ALREADY_ENABLED, RESTORED }

    interface Shell {
        // Null means that the command failed, including a non-zero exit code.
        String run(String command);
    }

    static State combine(State prior, State next) {
        if (prior == State.DISABLED || next == State.DISABLED) return State.DISABLED;
        if (prior == State.REMOVED || next == State.REMOVED) return State.REMOVED;
        if (prior == State.ENABLED || next == State.ENABLED) return State.ENABLED;
        if (prior == State.UNKNOWN || next == State.UNKNOWN) return State.UNKNOWN;
        return State.ABSENT;
    }

    static boolean warning(State state, boolean color) {
        return state == State.DISABLED || state == State.REMOVED
                || (color && (state == State.ABSENT || state == State.UNKNOWN));
    }

    private static boolean containsLine(String list, String exact) {
        if (list == null) return false;
        for (String line : list.split("\n")) if (line.trim().equals(exact)) return true;
        return false;
    }

    private static boolean sameUser(Shell shell, int user, String app, int uid) {
        return Integer.toString(user).equals(shell.run("am get-current-user"))
                && containsLine(shell.run("cmd package list packages -U --user " + user + " " + app),
                        "package:" + app + " uid:" + uid);
    }

    private static State query(Shell shell, int user, String pkg) {
        // Limit package manager output to the named OEM component, then require an exact match.
        String head = "cmd package list packages -s --user " + user + " ";
        String exact = "package:" + pkg;
        String all = shell.run(head + "-u " + pkg);
        if (all == null) return State.UNKNOWN;
        if (!containsLine(all, exact)) {
            if (all.isEmpty() || all.startsWith("package:")) return State.ABSENT;
            return State.UNKNOWN;
        }
        String enabled = shell.run(head + "-e " + pkg);
        if (enabled == null) return State.UNKNOWN;
        if (containsLine(enabled, exact)) return State.ENABLED;
        String disabled = shell.run(head + "-d " + pkg);
        if (disabled == null) return State.UNKNOWN;
        if (containsLine(disabled, exact)) return State.DISABLED;
        String installed = shell.run(head + pkg);
        return installed != null && !containsLine(installed, exact)
                && (installed.isEmpty() || installed.startsWith("package:"))
                ? State.REMOVED : State.UNKNOWN;
    }

    static Result repair(Shell shell, String[] packages, String app, int uid) {
        if (packages.length == 0) return Result.NO_COPY;
        // Never act on another user, even when Shizuku is supplied by the owner profile.
        String current = shell.run("am get-current-user");
        if (current == null || !current.matches("[0-9]{1,6}") || !app.matches("[a-zA-Z0-9_.]+")) {
            return Result.FAILED;
        }
        int user = Integer.parseInt(current);
        if (!sameUser(shell, user, app, uid)) return Result.FAILED;
        List<String> pending = new ArrayList<>();
        boolean found = false;
        for (String pkg : packages) {
            if (!pkg.matches("[a-z0-9_.]+")) return Result.FAILED;
            State state = query(shell, user, pkg);
            if (state == State.UNKNOWN) return Result.FAILED;
            if (state == State.ABSENT) continue;
            found = true;
            if (state != State.ENABLED) pending.add(pkg);
        }
        if (!found) return Result.NO_COPY;
        if (pending.isEmpty()) return Result.ALREADY_ENABLED;
        for (String pkg : pending) {
            if (!sameUser(shell, user, app, uid)) return Result.FAILED;
            State state = query(shell, user, pkg);
            if (state == State.REMOVED) {
                if (shell.run("cmd package install-existing --user " + user + " " + pkg) == null)
                    return Result.FAILED;
                state = query(shell, user, pkg);
            }
            if (state == State.DISABLED) {
                if (shell.run("pm enable --user " + user + " " + pkg) == null)
                    return Result.FAILED;
                state = query(shell, user, pkg);
            }
            if (state != State.ENABLED) return Result.FAILED;
        }
        return Result.RESTORED;
    }

    private WalletRecovery() {}
}
