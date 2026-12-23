package com.personal.probetest;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private EditText packageInput;
    private EditText uidInput;
    private TextView output;
    private volatile String activeTargetPackage;
    private volatile String activeUidText;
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
        description.setText("Read-only PackageManager and activity-resolution tests. "
                + "The probe declares A and B in <queries> so normal Android package "
                + "visibility should not hide them first.");
        description.setTextSize(14);
        description.setPadding(0, dp(8), 0, dp(12));
        root.addView(description);

        packageInput = new EditText(this);
        packageInput.setSingleLine(true);
        packageInput.setText("com.personal.abuid.a");
        packageInput.setHint("Target package");
        root.addView(packageInput);

        uidInput = new EditText(this);
        uidInput.setSingleLine(true);
        uidInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        uidInput.setHint("Optional UID for getPackagesForUid");
        root.addView(uidInput);

        addButton(root, "Run lookup probes", v -> runAsync(this::runLookupProbes));
        addButton(root, "Run package-list probes", v -> runAsync(this::runListProbes));
        addButton(root, "Run launcher-resolution probes", v -> runAsync(this::runLauncherProbes));
        addButton(root, "Run all read-only probes", v -> runAsync(this::runAllProbes));
        addButton(root, "Try launching target app", v -> runAsync(this::tryLaunchTarget));
        addButton(root, "Clear log", v -> clearLog());
        addButton(root, "Share log", v -> shareLog());

        ScrollView scroll = new ScrollView(this);
        output = new TextView(this);
        output.setTextSize(12);
        output.setTextIsSelectable(true);
        output.setPadding(0, dp(12), 0, dp(12));
        scroll.addView(output, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = dp(8);
        root.addView(scroll, scrollParams);

        setContentView(root);
        append("Ready. Caller UID=" + android.os.Process.myUid()
                + ", package=" + getPackageName());
        append("Android API=" + android.os.Build.VERSION.SDK_INT);
    }

    private void runAllProbes() {
        runLookupProbes();
        runListProbes();
        runLauncherProbes();
    }

    private void runLookupProbes() {
        String target = getTargetPackage();
        if (target == null) return;
        PackageManager pm = getPackageManager();
        appendSection("PACKAGE LOOKUPS: " + target);

        try {
            PackageInfo info = pm.getPackageInfo(target, 0);
            append("getPackageInfo: FOUND; version=" + info.versionName
                    + "; appUid=" + (info.applicationInfo == null ? "?" : info.applicationInfo.uid));
        } catch (PackageManager.NameNotFoundException e) {
            append("getPackageInfo: NOT FOUND (" + e.getClass().getSimpleName() + ")");
        } catch (Throwable t) {
            appendFailure("getPackageInfo", t);
        }

        try {
            ApplicationInfo info = pm.getApplicationInfo(target, 0);
            append("getApplicationInfo: FOUND; uid=" + info.uid
                    + "; enabled=" + info.enabled);
        } catch (PackageManager.NameNotFoundException e) {
            append("getApplicationInfo: NOT FOUND (" + e.getClass().getSimpleName() + ")");
        } catch (Throwable t) {
            appendFailure("getApplicationInfo", t);
        }

        try {
            int uid = pm.getPackageUid(target, 0);
            append("getPackageUid: FOUND; uid=" + uid);
        } catch (PackageManager.NameNotFoundException e) {
            append("getPackageUid: NOT FOUND");
        } catch (Throwable t) {
            appendFailure("getPackageUid", t);
        }
    }

    private void runListProbes() {
        String target = getTargetPackage();
        if (target == null) return;
        PackageManager pm = getPackageManager();
        appendSection("PACKAGE LISTS: " + target);

        try {
            List<PackageInfo> packages = pm.getInstalledPackages(0);
            boolean found = false;
            for (PackageInfo info : packages) {
                if (target.equals(info.packageName)) {
                    found = true;
                    break;
                }
            }
            append("getInstalledPackages: " + (found ? "PRESENT" : "ABSENT")
                    + "; returnedCount=" + packages.size());
        } catch (Throwable t) {
            appendFailure("getInstalledPackages", t);
        }

        try {
            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
            boolean found = false;
            for (ApplicationInfo info : apps) {
                if (target.equals(info.packageName)) {
                    found = true;
                    break;
                }
            }
            append("getInstalledApplications: " + (found ? "PRESENT" : "ABSENT")
                    + "; returnedCount=" + apps.size());
        } catch (Throwable t) {
            appendFailure("getInstalledApplications", t);
        }

        String uidText = activeUidText;
        if (!uidText.isEmpty()) {
            try {
                int uid = Integer.parseInt(uidText);
                String[] names = pm.getPackagesForUid(uid);
                boolean found = false;
                if (names != null) {
                    for (String name : names) {
                        if (target.equals(name)) found = true;
                    }
                }
                append("getPackagesForUid(" + uid + "): "
                        + (names == null ? "null" : java.util.Arrays.toString(names))
                        + "; target=" + (found ? "PRESENT" : "ABSENT"));
            } catch (Throwable t) {
                appendFailure("getPackagesForUid", t);
            }
        } else {
            append("getPackagesForUid: SKIPPED (enter a UID to run this probe)");
        }
    }

    private void runLauncherProbes() {
        String target = getTargetPackage();
        if (target == null) return;
        PackageManager pm = getPackageManager();
        appendSection("LAUNCHER RESOLUTION: " + target);

        try {
            Intent query = new Intent(Intent.ACTION_MAIN);
            query.addCategory(Intent.CATEGORY_LAUNCHER);
            query.setPackage(target);
            List<ResolveInfo> activities = pm.queryIntentActivities(query, 0);
            append("queryIntentActivities: " + activities.size() + " result(s)");
            for (ResolveInfo info : activities) {
                if (info.activityInfo != null) {
                    append("  activity=" + info.activityInfo.packageName + "/"
                            + info.activityInfo.name);
                }
            }
        } catch (Throwable t) {
            appendFailure("queryIntentActivities", t);
        }

        Intent launch = null;
        try {
            launch = pm.getLaunchIntentForPackage(target);
            append("getLaunchIntentForPackage: " + (launch == null ? "NULL" : "FOUND"));
            if (launch != null) append("  component=" + launch.getComponent());
        } catch (Throwable t) {
            appendFailure("getLaunchIntentForPackage", t);
        }

        if (launch != null) {
            try {
                ResolveInfo resolved = pm.resolveActivity(launch, 0);
                append("resolveActivity(launchIntent): "
                        + (resolved == null ? "NULL" : resolved.activityInfo == null
                        ? "FOUND (no ActivityInfo)" : resolved.activityInfo.name));
            } catch (Throwable t) {
                appendFailure("resolveActivity", t);
            }
        }
    }

    private void tryLaunchTarget() {
        String target = getTargetPackage();
        if (target == null) return;
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(target);
            if (launch == null) {
                append("startActivity: SKIPPED because getLaunchIntentForPackage returned NULL");
                return;
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            append("startActivity: REQUEST ACCEPTED for " + target);
        } catch (ActivityNotFoundException e) {
            append("startActivity: ACTIVITY NOT FOUND");
        } catch (SecurityException e) {
            append("startActivity: BLOCKED BY SECURITY (" + e + ")");
        } catch (Throwable t) {
            appendFailure("startActivity", t);
        }
    }

    private String getTargetPackage() {
        return activeTargetPackage;
    }

    private void runAsync(Runnable task) {
        String target = packageInput.getText().toString().trim();
        String uid = uidInput.getText().toString().trim();
        if (target.isEmpty()) {
            append("ERROR: enter a target package name.");
            return;
        }
        activeTargetPackage = target;
        activeUidText = uid;
        new Thread(() -> {
            appendSection("RUN STARTED: " + activeTargetPackage);
            task.run();
            appendSection("RUN FINISHED");
        }, "ProbeRunner").start();
    }

    private void appendFailure(String operation, Throwable error) {
        append(operation + ": ERROR " + error.getClass().getSimpleName()
                + ": " + String.valueOf(error.getMessage()));
    }

    private void appendSection(String title) {
        append("\n=== " + title + " ===");
    }

    private void append(String message) {
        String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date());
        synchronized (logLock) {
            log.append(time).append("  ").append(message).append('\n');
        }
        runOnUiThread(() -> output.setText(log.toString()));
    }

    private void clearLog() {
        synchronized (logLock) {
            log.setLength(0);
        }
        output.setText("");
    }

    private void shareLog() {
        String contents;
        synchronized (logLock) {
            contents = log.toString();
        }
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
