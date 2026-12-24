package com.ttanga.updatecontrol;

import android.os.Parcel;
import android.os.RemoteException;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class CommandService extends ICommandService.Stub {
    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == 16777115) {
            System.exit(0);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    private static final Set<String> ALLOWED_PACKAGES = new HashSet<>(Arrays.asList(
            "com.wssyncmldm", "com.sec.android.soagent"
    ));

    private String run(String command) throws Exception {
        Process process = new ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (InputStream input = process.getInputStream()) {
            byte[] buffer = new byte[1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        }
        int exitCode = process.waitFor();
        String result = output.toString("UTF-8").trim();
        if (exitCode != 0) throw new IllegalStateException(
                result.isEmpty() ? "Command failed (exit " + exitCode + ")" : result);
        return result;
    }

    private void checkPackage(String packageName) {
        if (!ALLOWED_PACKAGES.contains(packageName))
            throw new IllegalArgumentException("Package is not allowed");
    }

    @Override
    public String getPackageState(String packageName) {
        try {
            checkPackage(packageName);
            String disabled = run("pm list packages -d --user 0");
            for (String line : disabled.split("\\r?\\n"))
                if (line.trim().equals("package:" + packageName)) return "disabled";
            String installed = run("pm list packages --user 0");
            for (String line : installed.split("\\r?\\n"))
                if (line.trim().equals("package:" + packageName)) return "enabled";
            return "not-installed";
        } catch (Exception e) {
            return "error: " + e.getMessage();
        }
    }

    @Override
    public String setPackageDisabled(String packageName, boolean disabled) {
        try {
            checkPackage(packageName);
            run(disabled
                    ? "pm disable-user --user 0 " + packageName
                    : "pm enable --user 0 " + packageName);
            String actual = getPackageState(packageName);
            String expected = disabled ? "disabled" : "enabled";
            return actual.equals(expected) ? actual : "verification-failed: " + actual;
        } catch (Exception e) {
            return "error: " + e.getMessage();
        }
    }

    @Override
    public String getOtaFlag() {
        try { return run("settings get global ota_disable_automatic_update"); }
        catch (Exception e) { return "error: " + e.getMessage(); }
    }

    @Override
    public String setOtaFlag(boolean disabled) {
        try {
            String value = disabled ? "1" : "0";
            run("settings put global ota_disable_automatic_update " + value);
            String actual = getOtaFlag();
            return actual.equals(value) ? actual : "verification-failed: " + actual;
        } catch (Exception e) {
            return "error: " + e.getMessage();
        }
    }
}
