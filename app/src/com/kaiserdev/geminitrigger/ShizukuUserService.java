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
        if (file == null) return "Файл APK не передан";
        long length = file.getStatSize();
        if (length <= 0) {
            try { file.close(); } catch (Exception ignored) {}
            return "Не удалось определить размер APK";
        }
        String first = runStreamInstall(file, length, new String[]{"pm", "install", "-r", "-S", Long.toString(length)});
        if ("".equals(first)) {
            try { file.close(); } catch (Exception ignored) {}
            return "";
        }
        // Fallback to `cmd package install` if `pm` failed or was restricted by OEM
        String second = first;
        try {
            java.io.FileInputStream fis = new java.io.FileInputStream(file.getFileDescriptor());
            fis.getChannel().position(0L);
            second = runStreamInstall(file, length,
                    new String[]{"cmd", "package", "install", "-r", "-S", Long.toString(length)});
        } catch (Exception ignored) {
        } finally {
            try { file.close(); } catch (Exception ignored) {}
        }
        if ("".equals(second)) return "";
        return (second != null && !second.isEmpty()) ? second : first;
    }

    private String runStreamInstall(ParcelFileDescriptor file, long length, String[] cmd) {
        Process process = null;
        try {
            process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            final StringBuilder output = new StringBuilder();
            final Process child = process;
            Thread drain = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = r.readLine()) != null;) {
                        if (output.length() < 2048) output.append(line).append('\n');
                    }
                } catch (Exception ignored) {}
            });
            drain.start();
            // Stream APK bytes into pm stdin; swallow Broken pipe so we ALWAYS read pm's real error message!
            java.io.FileInputStream fis = new java.io.FileInputStream(file.getFileDescriptor());
            try {
                fis.getChannel().position(0L);
            } catch (Exception ignored) {}
            try (OutputStream stdin = process.getOutputStream()) {
                byte[] buf = new byte[131072];
                long remaining = length;
                while (remaining > 0) {
                    int toRead = (int) Math.min(buf.length, remaining);
                    int n = fis.read(buf, 0, toRead);
                    if (n <= 0) break;
                    stdin.write(buf, 0, n);
                    remaining -= n;
                }
                stdin.flush();
            } catch (Exception ignored) {
                // Early exit from pm/cmd closes stdin; wait for drain to capture the exact Failure [...] reason.
            }
            if (!process.waitFor(150, TimeUnit.SECONDS)) {
                return "Превышено время ожидания установки — проверьте в системе";
            }
            drain.join(1500);
            String outStr = output.toString().trim();
            if (process.exitValue() == 0 && !outStr.contains("Failure [")) return "";
            return outStr.isEmpty() ? "Android отклонил установку" : outStr;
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
