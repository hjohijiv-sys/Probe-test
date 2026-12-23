# AppList Hider Probe

A small Android test app for exercising PackageManager visibility and activity-resolution paths against AppList Hider on Android 12 (API 31).

## Purpose

The probe declares the two controlled test packages, `com.personal.abuid.a` and `com.personal.abuid.b`, in its `<queries>` manifest section. This makes them ordinarily queryable by the probe app, so a missing result is not merely Android's default package-visibility restriction. AppList Hider should still filter a package that is present in its hidden list.

The first version is read-only: it performs package lookups, package/application list queries, UID package enumeration (when a UID is supplied), launcher activity resolution, and an optional launch attempt. It does not uninstall, clear data, change AppOps, suspend, disable, or otherwise modify packages.

## Build

Open the project in Android Studio, or build with Gradle:

```sh
gradle assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Device

Designed initially for the Moto G22 / Android 12 (API 31). The app itself does not require root or special permissions.

## Test flow

1. Install the probe and ensure the test package(s) are installed.
2. Keep the package being tested out of Android's ordinary visibility restrictions by using the declared `<queries>` entries.
3. Enter the target package and optionally its UID.
4. Run the read-only probes and compare the results with AppList Hider's system_server logs.
5. Repeat with the target added to or removed from `/data/system/applist-hider/hidden.list`.

A result of `NOT FOUND` alone does not identify which layer filtered the package; correlate it with the module's hook logs.

## Safety

This app is a diagnostic tool. No destructive package-management actions are included in this initial version.
