package com.personal.probetest;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

import java.lang.reflect.Array;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private EditText packageInput;
    private EditText uidInput;
    private EditText permissionInput;
    private TextView output;
    private volatile String activeTargetPackage;
    private volatile String activeUidText;
    private volatile String activePermission;
    private final StringBuilder log = new StringBuilder();
    private final Object logLock = new Object();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView heading = new TextView(this);
        heading.setText("AppList Hider Probe");
        heading.setTextSize(22);
        root.addView(heading);

        TextView description = new TextView(this);
        description.setText("PackageManager visibility tests plus direct Binder probes for " +
                "enforcement APIs. Direct calls bypass client-side package lookup, not Android " +
                "permissions. A hook is validated only when its matching AppList Hider log appears.");
        description.setTextSize(13);
        description.setPadding(0, dp(8), 0, dp(10));
        root.addView(description);

        packageInput = new EditText(this);
        packageInput.setSingleLine(true);
        packageInput.setText("com.personal.abuid.a");
        packageInput.setHint("Target package");
        root.addView(packageInput);

        uidInput = new EditText(this);
        uidInput.setSingleLine(true);
        uidInput.setHint("Full UID (required for UID-wide tests)");
        root.addView(uidInput);

        permissionInput = new EditText(this);
        permissionInput.setSingleLine(true);
        permissionInput.setText("android.permission.CAMERA");
        permissionInput.setHint("Runtime permission to revoke");
        root.addView(permissionInput);

        addButton(root, "Run all read-only probes", v -> runAsync(this::runAllReadOnly));
        addButton(root, "Run all direct enforcement probes", v -> runAsync(this::runAllEnforcement));
        addButton(root, "Test app enable/disable", v -> runAsync(this::testApplicationEnabled));
        addButton(root, "Test component enable/disable", v -> runAsync(this::testComponentEnabled));
        addButton(root, "Test package suspension", v -> runAsync(this::testSuspension));
        addButton(root, "Test package hidden state", v -> runAsync(this::testApplicationHidden));
        addButton(root, "Test AppOps setMode", v -> runAsync(this::testAppOpsSetMode));
        addButton(root, "Test AppOps setUidMode", v -> runAsync(this::testAppOpsSetUidMode));
        addButton(root, "Test AppOps resetAllModes", v -> runAsync(this::testAppOpsReset));
        addButton(root, "Test runtime permission revoke", v -> runAsync(this::testRevokePermission));
        addButton(root, "Test killPackageDependents", v -> runAsync(this::testKillDependents));
        addButton(root, "Test killUid", v -> runAsync(() -> testKillUid("killUid")));
        addButton(root, "Test killUidForPermissionChange", v -> runAsync(() -> testKillUid("killUidForPermissionChange")));
        addButton(root, "Test shared-UID kill as shell (root required)", v -> runAsync(() -> testKillUidAsShell("killUid")));
        addButton(root, "Test permission-change kill as shell (root required)", v -> runAsync(() -> testKillUidAsShell("killUidForPermissionChange")));
        addButton(root, "Test recent-task filtering", v -> runAsync(this::testRecentTasks));
        addButton(root, "Test recent tasks as shell (root required)", v -> runAsync(this::testRecentTasksAsShell));
        addButton(root, "Try launching target app", v -> runAsync(this::tryLaunchTarget));
        addButton(root, "Clear log", v -> clearLog());
        addButton(root, "Share log", v -> shareLog());

        TextView outputHeading = new TextView(this);
        outputHeading.setText("Probe results");
        outputHeading.setTextSize(18);
        outputHeading.setPadding(0, dp(16), 0, dp(4));
        root.addView(outputHeading);

        output = new TextView(this);
        output.setTextSize(12);
        output.setTextIsSelectable(true);
        output.setPadding(0, dp(8), 0, dp(12));
        root.addView(output, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // The entire screen, including every button and the output log, must scroll.
        ScrollView pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        setContentView(pageScroll);

        append("Ready. Caller UID=" + Process.myUid() + ", package=" + getPackageName());
        append("Android API=" + android.os.Build.VERSION.SDK_INT);
        append("Direct Binder probes use the app's real UID; no root identity is adopted.");
    }

    // ---- Existing PackageManager visibility coverage ----

    private void runAllReadOnly() {
        runLookupProbes();
        runListProbes();
        runLauncherProbes();
    }

    private void runLookupProbes() {
        String target = getTargetPackage();
        PackageManager pm = getPackageManager();
        appendSection("PACKAGE LOOKUPS: " + target);
        try {
            PackageInfo info = pm.getPackageInfo(target, 0);
            append("getPackageInfo: FOUND; uid=" +
                    (info.applicationInfo == null ? "?" : info.applicationInfo.uid));
        } catch (Throwable t) { appendFailure("getPackageInfo", t); }
        try {
            ApplicationInfo info = pm.getApplicationInfo(target, 0);
            append("getApplicationInfo: FOUND; uid=" + info.uid + "; enabled=" + info.enabled);
        } catch (Throwable t) { appendFailure("getApplicationInfo", t); }
        try {
            append("getPackageUid: " + pm.getPackageUid(target, 0));
        } catch (Throwable t) { appendFailure("getPackageUid", t); }
    }

    private void runListProbes() {
        String target = getTargetPackage();
        appendSection("PACKAGE LISTS: " + target);
        try {
            List<PackageInfo> packages = getPackageManager().getInstalledPackages(0);
            boolean found = false;
            for (PackageInfo info : packages) if (target.equals(info.packageName)) found = true;
            append("getInstalledPackages: " + (found ? "PRESENT" : "ABSENT")
                    + "; count=" + packages.size());
        } catch (Throwable t) { appendFailure("getInstalledPackages", t); }
        try {
            List<ApplicationInfo> apps = getPackageManager().getInstalledApplications(0);
            boolean found = false;
            for (ApplicationInfo info : apps) if (target.equals(info.packageName)) found = true;
            append("getInstalledApplications: " + (found ? "PRESENT" : "ABSENT")
                    + "; count=" + apps.size());
        } catch (Throwable t) { appendFailure("getInstalledApplications", t); }
        String uidText = activeUidText;
        if (!uidText.isEmpty()) {
            try {
                int uid = Integer.parseInt(uidText);
                String[] names = getPackageManager().getPackagesForUid(uid);
                append("getPackagesForUid(" + uid + "): " +
                        java.util.Arrays.toString(names));
            } catch (Throwable t) { appendFailure("getPackagesForUid", t); }
        } else append("getPackagesForUid: SKIPPED (enter full UID)");
    }

    private void runLauncherProbes() {
        String target = getTargetPackage();
        appendSection("LAUNCHER RESOLUTION: " + target);
        try {
            Intent query = new Intent(Intent.ACTION_MAIN);
            query.addCategory(Intent.CATEGORY_LAUNCHER);
            query.setPackage(target);
            List<ResolveInfo> list = getPackageManager().queryIntentActivities(query, 0);
            append("queryIntentActivities: " + list.size() + " result(s)");
            for (ResolveInfo ri : list) {
                if (ri.activityInfo != null) append("  " + ri.activityInfo.packageName
                        + "/" + ri.activityInfo.name);
            }
        } catch (Throwable t) { appendFailure("queryIntentActivities", t); }
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(target);
            append("getLaunchIntentForPackage: " + (launch == null ? "NULL" : launch));
            if (launch != null) {
                ResolveInfo resolved = getPackageManager().resolveActivity(launch, 0);
                append("resolveActivity: " + (resolved == null ? "NULL" : resolved));
            }
        } catch (Throwable t) { appendFailure("launcher resolution", t); }
    }

    // ---- Direct Binder enforcement probes ----

    private void runAllEnforcement() {
        // Explicitly user-triggered: these calls target only the configured test package/UID.
        runStep("application enabled state", this::testApplicationEnabled);
        runStep("component enabled state", this::testComponentEnabled);
        runStep("package suspension", this::testSuspension);
        runStep("application hidden state", this::testApplicationHidden);
        runStep("AppOps setMode", this::testAppOpsSetMode);
        runStep("AppOps setUidMode", this::testAppOpsSetUidMode);
        runStep("AppOps resetAllModes", this::testAppOpsReset);
        runStep("runtime permission revoke", this::testRevokePermission);
        // Exercise UID-wide shared-process filtering before the package-dependent kill.
        runStep("killUid shared-UID filtering as shell", () -> testKillUidAsShell("killUid"));
        runStep("killUidForPermissionChange as shell", () -> testKillUidAsShell("killUidForPermissionChange"));
        runStep("killPackageDependents", this::testKillDependents);
        runStep("recent-task filtering as shell", this::testRecentTasksAsShell);
    }

    private void runStep(String label, Runnable step) {
        try { step.run(); }
        catch (Throwable t) { appendFailure("suite step " + label, t); }
    }

    private void testApplicationEnabled() {
        String target = getTargetPackage();
        appendSection("setApplicationEnabledSetting: " + target);
        invokeService("package", "android.content.pm.IPackageManager$Stub",
                "setApplicationEnabledSetting",
                new Object[]{target, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        0, userId(), getPackageName()});
    }

    private void testComponentEnabled() {
        String target = getTargetPackage();
        appendSection("setComponentEnabledSetting: " + target);
        ComponentName component = new ComponentName(target, target + ".ProbeComponent");
        invokeService("package", "android.content.pm.IPackageManager$Stub",
                "setComponentEnabledSetting",
                new Object[]{component, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        0, userId(), getPackageName()});
    }

    private void testSuspension() {
        String target = getTargetPackage();
        appendSection("setPackagesSuspendedAsUser: " + target);
        invokeService("package", "android.content.pm.IPackageManager$Stub",
                "setPackagesSuspendedAsUser",
                new Object[]{new String[]{target}, true, null, null, null,
                        getPackageName(), userId()});
    }

    private void testApplicationHidden() {
        String target = getTargetPackage();
        appendSection("setApplicationHiddenSettingAsUser: " + target);
        invokeService("package", "android.content.pm.IPackageManager$Stub",
                "setApplicationHiddenSettingAsUser",
                new Object[]{target, true, userId()});
    }

    private void testAppOpsSetMode() {
        String target = getTargetPackage();
        int uid = targetUid();
        appendSection("AppOpsService.setMode: " + target + " uid=" + uid);
        invokeService("appops", "com.android.internal.app.IAppOpsService$Stub",
                "setMode", new Object[]{26, uid, target, 1});
    }

    private void testAppOpsSetUidMode() {
        int uid = targetUid();
        appendSection("AppOpsService.setUidMode: uid=" + uid);
        invokeService("appops", "com.android.internal.app.IAppOpsService$Stub",
                "setUidMode", new Object[]{26, uid, 1});
    }

    private void testAppOpsReset() {
        String target = getTargetPackage();
        appendSection("AppOpsService.resetAllModes: " + target);
        invokeService("appops", "com.android.internal.app.IAppOpsService$Stub",
                "resetAllModes", new Object[]{userId(), target});
    }

    private void testRevokePermission() {
        String target = getTargetPackage();
        String permission = activePermission;
        appendSection("PermissionManagerService.revokeRuntimePermission: "
                + target + " / " + permission);
        invokeService("permission", "android.permission.IPermissionManager$Stub",
                "revokeRuntimePermission",
                new Object[]{target, permission, userId(), "AppList Hider Probe"});
    }

    private void testKillDependents() {
        String target = getTargetPackage();
        appendSection("ActivityManagerService.killPackageDependents: " + target);
        invokeService("activity", "android.app.IActivityManager$Stub",
                "killPackageDependents", new Object[]{target, userId()});
    }

    private void testKillUid(String method) {
        int uid = targetUid();
        int appId = uid % 100000;
        int user = uid / 100000;
        appendSection("ActivityManagerService." + method + ": uid=" + uid
                + " appId=" + appId + " userId=" + user);
        invokeService("activity", "android.app.IActivityManager$Stub",
                method, new Object[]{appId, user, "AppList Hider Probe"});
    }

    private void testRecentTasksAsShell() {
        appendSection("getRecentTasks as shell UID 2000");
        runShellProbe("recentTasks", String.valueOf(userId()));
    }

    private void testKillUidAsShell(String method) {
        int uid = targetUid();
        appendSection(method + " as shell UID 2000; target UID=" + uid);
        runShellProbe(method, String.valueOf(uid));
    }

    private void runShellProbe(String operation, String argument) {
        try {
            String apkPath = getApplicationInfo().sourceDir;
            String inner = "id; cat /proc/self/attr/current; CLASSPATH=" + shellQuote(apkPath)
                    + " app_process /system/bin com.personal.probetest.ShellRecentTasksProbe "
                    + shellQuote(operation) + " " + shellQuote(argument);
            // MagiskSU must grant this app root. It then drops capabilities and starts
            // app_process as the real Android shell identity (UID/GID 2000).
            java.lang.Process process = new ProcessBuilder(
                    "su", "--drop-cap", "-Z", "u:r:shell:s0", "2000", "-c", inner)
                    .redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) append("shell-probe: " + line);
            }
            int exit = process.waitFor();
            append("shell app_process exitCode=" + exit);
        } catch (Throwable t) {
            appendFailure("shell probe " + operation + " (root grant may be required)", t);
        }
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void testRecentTasks() {
        appendSection("ActivityTaskManagerService.getRecentTasks");
        Object result = invokeService("activity_task",
                "android.app.IActivityTaskManager$Stub", "getRecentTasks",
                new Object[]{50, 0, userId()});
        if (result == null) {
            append("Recent-task result unavailable; check the Binder error above.");
            return;
        }
        try {
            Object listObject = result.getClass().getMethod("getList").invoke(result);
            if (listObject instanceof List) {
                int count = 0;
                for (Object item : (List<?>) listObject) {
                    String packageName = recentTaskPackage(item);
                    if (packageName != null) {
                        count++;
                        append("recent task package=" + packageName);
                    }
                }
                append("Recent-task entries with identifiable package=" + count);
                append("Compare with target; absence alone is not proof unless target had a recent task.");
            } else append("Unexpected recent-task payload: " + listObject);
        } catch (Throwable t) { appendFailure("read recent-task result", t); }
    }

    private String recentTaskPackage(Object task) {
        for (String field : new String[]{"realActivity", "topActivity", "baseActivity", "origActivity"}) {
            try {
                Object value = task.getClass().getField(field).get(task);
                if (value instanceof ComponentName) return ((ComponentName) value).getPackageName();
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private int targetUid() {
        String value = activeUidText;
        if (!value.isEmpty()) return Integer.parseInt(value);
        try { return getPackageManager().getPackageUid(getTargetPackage(), 0); }
        catch (Throwable t) {
            throw new IllegalStateException("Enter the target's full UID; PackageManager lookup failed.", t);
        }
    }

    private int userId() {
        String value = activeUidText;
        if (!value.isEmpty()) return Integer.parseInt(value) / 100000;
        return Process.myUid() / 100000;
    }

    private Object invokeService(String serviceName, String stubName,
                                 String methodName, Object[] args) {
        try {
            exemptHiddenApi();
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) serviceManager.getMethod("getService", String.class)
                    .invoke(null, serviceName);
            if (binder == null) throw new IllegalStateException("Binder service not found: " + serviceName);
            Class<?> stub = Class.forName(stubName);
            Class<?> binderClass = Class.forName("android.os.IBinder");
            Object service = stub.getMethod("asInterface", binderClass).invoke(null, binder);
            if (service == null) throw new IllegalStateException("asInterface returned null: " + stubName);

            Method selected = null;
            for (Method method : service.getClass().getMethods()) {
                if (!method.getName().equals(methodName) || method.getParameterTypes().length != args.length) continue;
                if (matches(method.getParameterTypes(), args)) { selected = method; break; }
            }
            if (selected == null) {
                for (Method method : stub.getInterfaces()[0].getMethods()) {
                    if (!method.getName().equals(methodName) || method.getParameterTypes().length != args.length) continue;
                    if (matches(method.getParameterTypes(), args)) { selected = method; break; }
                }
            }
            if (selected == null) throw new NoSuchMethodException(
                    stubName + "." + methodName + " with " + args.length + " arguments");
            selected.setAccessible(true);
            Object result = selected.invoke(service, args);
            append("Binder call dispatched: " + methodName + selected.toGenericString());
            append("Return: " + formatResult(result));
            return result;
        } catch (Throwable error) {
            Throwable cause = error;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            appendFailure("Binder " + serviceName + "." + methodName, cause);
            return null;
        }
    }

    private boolean matches(Class<?>[] types, Object[] args) {
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null) {
                if (types[i].isPrimitive()) return false;
                continue;
            }
            Class<?> expected = types[i].isPrimitive() ? boxed(types[i]) : types[i];
            if (!expected.isAssignableFrom(args[i].getClass())) return false;
        }
        return true;
    }

    private Class<?> boxed(Class<?> type) {
        if (type == int.class) return Integer.class;
        if (type == boolean.class) return Boolean.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        return type;
    }

    private static volatile boolean hiddenApiExemptionsEnabled;

    private void exemptHiddenApi() {
        if (hiddenApiExemptionsEnabled) return;
        synchronized (MainActivity.class) {
            if (hiddenApiExemptionsEnabled) return;
            boolean enabled = HiddenApiBypass.setHiddenApiExemptions(
                    "Landroid/", "Lcom/android/internal/", "Ldalvik/system/");
            if (!enabled) throw new IllegalStateException(
                    "LSPosed HiddenApiBypass could not enable required API access.");
            hiddenApiExemptionsEnabled = true;
            append("Hidden API access initialized with LSPosed HiddenApiBypass.");
        }
    }

    private String formatResult(Object result) {
        if (result == null) return "null";
        if (result.getClass().isArray()) {
            int n = Array.getLength(result);
            List<String> values = new ArrayList<>();
            for (int i = 0; i < n; i++) values.add(String.valueOf(Array.get(result, i)));
            return values.toString();
        }
        return String.valueOf(result);
    }

    // ---- Utilities ----

    private String getTargetPackage() { return activeTargetPackage; }

    private void runAsync(Runnable task) {
        String target = packageInput.getText().toString().trim();
        String uid = uidInput.getText().toString().trim();
        String permission = permissionInput.getText().toString().trim();
        if (target.isEmpty()) { append("ERROR: enter a target package."); return; }
        activeTargetPackage = target;
        activeUidText = uid;
        activePermission = permission.isEmpty() ? "android.permission.CAMERA" : permission;
        new Thread(() -> {
            appendSection("RUN STARTED: " + activeTargetPackage);
            try { task.run(); }
            catch (Throwable t) { appendFailure("probe", t); }
            appendSection("RUN FINISHED");
        }, "ProbeRunner").start();
    }

    private void tryLaunchTarget() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(getTargetPackage());
            if (launch == null) { append("Launch skipped: no launch intent."); return; }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            append("Launch request accepted.");
        } catch (Throwable t) { appendFailure("startActivity", t); }
    }

    private void appendFailure(String operation, Throwable error) {
        append(operation + ": ERROR " + error.getClass().getSimpleName()
                + ": " + String.valueOf(error.getMessage()));
    }

    private void appendSection(String title) { append("\n=== " + title + " ==="); }

    private void append(String message) {
        String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date());
        synchronized (logLock) { log.append(time).append("  ").append(message).append('\n'); }
        runOnUiThread(() -> output.setText(log.toString()));
    }

    private void clearLog() {
        synchronized (logLock) { log.setLength(0); }
        output.setText("");
    }

    private void shareLog() {
        String contents;
        synchronized (logLock) { contents = log.toString(); }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, "AppList Hider Probe log");
        share.putExtra(Intent.EXTRA_TEXT, contents);
        startActivity(Intent.createChooser(share, "Share probe log"));
    }

    private void addButton(LinearLayout parent, String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(listener);
        parent.addView(button);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
