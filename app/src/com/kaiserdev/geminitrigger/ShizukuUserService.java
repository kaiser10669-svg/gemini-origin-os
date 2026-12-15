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

    /** Stream a confirmed, private staging file. Never pass a URI or a caller's path to pm. */
    @Override public String installApk(ParcelFileDescriptor file) {
        Process process = null;
        try (InputStream apk = new ParcelFileDescriptor.AutoCloseInputStream(file)) {
            long length = file.getStatSize();
            if (length <= 0) return "Не удалось определить размер APK";
            process = new ProcessBuilder("pm", "install", "-r", "--user", "current",
                    "-S", Long.toString(length)).redirectErrorStream(true).start();
            StringBuilder output = new StringBuilder();
            final Process child = process;
            Thread drain = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = r.readLine()) != null;)
                        if (output.length() < 2048) output.append(line).append('\n');
                } catch (Exception ignored) {}
            });
            drain.start();
            // With -S and no path pm reads stdin. Android 17 rejects a trailing dash.
            try (OutputStream stdin = process.getOutputStream()) {
                byte[] buf = new byte[131072];
                for (int n; (n = apk.read(buf)) != -1;) stdin.write(buf,0,n);
            }
            if (!process.waitFor(150,TimeUnit.SECONDS)) return "Проверьте результат установки в настройках Android";
            drain.join(1000);
            if (process.exitValue() == 0) return "";
            return output.length() == 0 ? "Android отклонил установку" : output.toString().trim();
        } catch (Exception e) {
            return "Не удалось передать APK. " + e.getMessage();
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}
