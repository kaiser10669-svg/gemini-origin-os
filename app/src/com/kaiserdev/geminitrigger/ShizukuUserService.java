package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.RemoteException;
import android.os.ParcelFileDescriptor;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Privileged Shizuku UserService running in shell (UID 2000) process space.
 * Bound cleanly via Shizuku.bindUserService() instead of deprecated IShizukuService.newProcess().
 */
public class ShizukuUserService extends IShizukuShellBridge.Stub {

    public ShizukuUserService() {
    }

    public ShizukuUserService(Context context) {
    }

    @Override
    public ShizukuHelper.ExecResult execShell(String command) throws RemoteException {
        ShizukuHelper.ExecResult res = new ShizukuHelper.ExecResult();
        if (command == null || command.trim().isEmpty()) {
            res.exitCode = -1;
            res.stderr = "Empty shell command";
            return res;
        }
        Process proc = null;
        try {
            proc = new ProcessBuilder("sh", "-c", command).start();
            final StringBuilder outSb = new StringBuilder();
            final StringBuilder errSb = new StringBuilder();
            final Process pRef = proc;

            Thread tOut = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (BufferedReader r = new BufferedReader(
                            new InputStreamReader(pRef.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            outSb.append(line).append('\n');
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Thread tErr = new Thread(new Runnable() {
                @Override
                public void run() {
                    try (BufferedReader r = new BufferedReader(
                            new InputStreamReader(pRef.getErrorStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            errSb.append(line).append('\n');
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            tOut.start();
            tErr.start();

            boolean finished = proc.waitFor(12, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                res.exitCode = -10;
                res.stderr = "Timeout executing shell command";
            } else {
                res.exitCode = proc.exitValue();
            }
            tOut.join(2500);
            tErr.join(2500);
            res.stdout = outSb.toString().trim();
            res.stderr = errSb.toString().trim();
            return res;
        } catch (Throwable t) {
            res.exitCode = -5;
            res.stderr = t.getClass().getSimpleName() + ": " + t.getMessage();
            return res;
        } finally {
            if (proc != null) {
                try {
                    proc.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Use only private, already confirmed descriptors. No URI, filename or shell text from the sender. */
    @Override public String installApk(ParcelFileDescriptor file) {
        return installSet(new ParcelFileDescriptor[]{file});
    }

    @Override public String installSet(ParcelFileDescriptor[] files) {
        if (files == null) return "Не переданы файлы APK.";
        String session = null;
        try {
            if (files.length == 0 || files.length > InstallerArchive.MAX_PARTS) return "Некорректный комплект APK.";
            long total = 0;
            for (ParcelFileDescriptor file : files) {
                if (file == null || file.getStatSize() <= 0 || file.getStatSize() > InstallerArchive.MAX_BYTES - total)
                    return "Некорректный размер APK.";
                total += file.getStatSize();
            }
            if (files.length == 1) {
                runInstall(files[0], "install", "--user", "current", "-r", "-S", Long.toString(total));
            } else {
                String created = runInstall(null, "install-create", "--user", "current", "-r", "-S", Long.toString(total));
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[([0-9]+)\\]").matcher(created);
                if (!m.find()) return "Android не вернул номер сессии.";
                session = m.group(1);
                for (int i=0; i<files.length; i++) {
                    runInstall(files[i], "install-write", "-S", Long.toString(files[i].getStatSize()),
                            session, "part" + i + ".apk", "-");
                }
                runInstall(null, "install-commit", session);
                session = null;
            }
            return "";
        } catch (Exception e) {
            return e.getMessage() == null ? "Не удалось установить пакет." : e.getMessage();
        } finally {
            if (session != null) try { runInstall(null, "install-abandon", session); } catch (Exception ignored) {}
            for (ParcelFileDescriptor fd : files) if (fd != null) try { fd.close(); } catch (Exception ignored) {}
        }
    }

    private static String runInstall(ParcelFileDescriptor file, String... args) throws Exception {
        java.util.List<String> command = new java.util.ArrayList<>();
        command.add("/system/bin/cmd");
        command.add("package");
        java.util.Collections.addAll(command, args);
        Process child = new ProcessBuilder(command).redirectErrorStream(true).start();
        try {
            StringBuffer output = new StringBuffer();
            Thread drain = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = r.readLine()) != null;) {
                        if (output.length() < 4096) output.append(line).append('\n');
                    }
                } catch (Exception ignored) {}
            });
            drain.start();
            long expected = file == null ? 0 : file.getStatSize();
            java.util.concurrent.FutureTask<Long> sender = new java.util.concurrent.FutureTask<>(() -> {
                long written = 0;
                try (OutputStream out = child.getOutputStream()) {
                    if (file != null) try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(file)) {
                        byte[] bytes = new byte[131072];
                        for (int n; (n = in.read(bytes)) != -1;) {
                            out.write(bytes, 0, n);
                            written += n;
                        }
                    }
                }
                return written;
            });
            new Thread(sender, "KaiInstallerStream").start();
            if (!child.waitFor(150, TimeUnit.SECONDS)) throw new java.io.IOException("Превышено время ожидания. Проверьте результат установки.");
            drain.join(2000L);
            String result = output.toString().trim();
            if (child.exitValue() != 0 || !result.contains("Success") || result.contains("Failure [")) {
                throw new java.io.IOException(result.isEmpty() ? "Android отклонил установку." : result);
            }
            if (sender.get(3, TimeUnit.SECONDS) != expected) throw new java.io.IOException("Передан неполный пакет.");
            return result;
        } finally {
            if (child.isAlive()) child.destroyForcibly();
        }
    }

    private static Object resolveAudioService() throws Exception {
        try {
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L");
        } catch (Throwable ignored) {
        }
        Class<?> sm = Class.forName("android.os.ServiceManager");
        Object binder = sm.getMethod("getService", String.class).invoke(null, "audio");
        if (binder == null) return null;
        Class<?> stub = Class.forName("android.media.IAudioService$Stub");
        return stub.getMethod("asInterface", Class.forName("android.os.IBinder")).invoke(null, binder);
    }

    @Override public int getMultiAudioFocus() {
        try {
            Object svc = resolveAudioService();
            if (svc != null) {
                Object val = svc.getClass().getMethod("isMultiAudioFocusEnabled").invoke(svc);
                if (val instanceof Boolean) return ((Boolean) val) ? 1 : 0;
            }
        } catch (Throwable ignored) {
        }
        try {
            ShizukuHelper.ExecResult r = execShell("dumpsys audio | grep -i 'Multi Audio Focus enabled' | head -n 1");
            if (r != null && r.stdout != null) {
                String lo = r.stdout.toLowerCase(java.util.Locale.ROOT);
                if (lo.contains(":true") || lo.contains(": true")) return 1;
                if (lo.contains(":false") || lo.contains(": false")) return 0;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    @Override public int setMultiAudioFocus(boolean enabled) {
        try {
            Object svc = resolveAudioService();
            if (svc != null) {
                svc.getClass().getMethod("setMultiAudioFocusEnabled", boolean.class).invoke(svc, enabled);
            }
        } catch (Throwable ignored) {
        }
        try {
            execShell("content insert --uri content://settings/system --bind name:s:multi_audio_focus_enabled --bind value:i:"
                    + (enabled ? "1" : "0"));
        } catch (Throwable ignored) {
        }
        return getMultiAudioFocus();
    }

    @Override public void destroy() {
        System.exit(0);
    }
}
