package com.samsung.music.qs.lagfix.app;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Restarts System UI through su, for the "System UI restart required" banner. Only runs on an
 * explicit tap and after a confirmation dialog. Xposed users normally have root (Magisk/KernelSU);
 * without it the caller tells the user to reboot instead.
 */
final class RootShell {
    private RootShell() {}

    /** Blocking; call off the main thread. @return null on success, else a short reason. */
    static String restartSystemUi() {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", "killall com.android.systemui")
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                return "root request timed out (was it approved?)";
            }
            if (process.exitValue() == 0) return null;
            return "su exited with " + process.exitValue() + read(process.getInputStream());
        } catch (java.io.IOException noSu) {
            return "root (su) not available";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "interrupted";
        } finally {
            if (process != null) process.destroy();
        }
    }

    private static String read(InputStream in) {
        try {
            byte[] bytes = new byte[300];
            int length = Math.max(0, in.read(bytes));
            String text = new String(bytes, 0, length, StandardCharsets.UTF_8).trim();
            return text.isEmpty() ? "" : ": " + text;
        } catch (Throwable ignored) {
            return "";
        }
    }
}
