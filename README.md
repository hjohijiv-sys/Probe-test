# AppList Hider Probe

Android 12 / API 31 diagnostic app for exercising AppList Hider visibility and enforcement hooks.

## What it tests

The manifest declares the controlled packages `com.personal.abuid.a` and `com.personal.abuid.b` in `<queries>`, so normal Android package visibility does not hide them from this probe by default.

### Read-only visibility probes
- `getPackageInfo`, `getApplicationInfo`, `getPackageUid`
- `getInstalledPackages`, `getInstalledApplications`, `getPackagesForUid`
- Launcher intent query/resolution

### Direct Binder enforcement probes
The app uses reflective access to Android's Binder service interfaces. This bypasses the client-side PackageManager lookup that previously prevented some tests from reaching their hooks. It does **not** adopt root or shell identity and does not bypass service permissions.

- Package state: `setApplicationEnabledSetting`, `setComponentEnabledSetting`, `setPackagesSuspendedAsUser`, `setApplicationHiddenSettingAsUser`
- AppOps: `setMode`, `setUidMode`, package-scoped `resetAllModes`
- Runtime permissions: `revokeRuntimePermission`
- Process handling: `killUid`, `killUidForPermissionChange`, `killPackageDependents`
- Recent tasks: `getRecentTasks`

The app logs the Binder method it dispatched and any returned value or exception. A call counts as reaching an AppList Hider hook only when the corresponding `[AppListHider]` log appears in system_server. A client-side error, permission denial, or missing method is not proof that the hook worked. The recent-task hook runs after the framework method returns, and UID-wide process-kill APIs require `KILL_UID`. The app therefore offers root-assisted launchers that start a tiny `app_process` helper as UID 2000 (shell), not UID 0, for recent-task retrieval and the two UID-kill operations. Approve the Magisk prompt only when you intend to run those tests.

## Important test conditions

1. Use only the empty controlled test packages A/B. Do not point mutating probes at production apps.
2. For package-specific tests, enter A as the target and keep A in `/data/system/applist-hider/hidden.list`.
3. For UID-wide tests (`setUidMode`, `killUid`, and `killUidForPermissionChange`), enter the **full UID** shared by A/B. The appId/userId are derived from that value.
4. To validate shared-UID process preservation, launch B first so its process is running, then target the shared UID in the `killUid` test. Verify B remains alive afterward.
5. The **Run all direct enforcement probes** button performs state-changing calls. If a hook is absent or fails, some calls may actually disable, suspend, hide, revoke a permission from, or terminate the test package. Use root to restore test state if necessary.
6. For shared-UID process filtering, launch B first, enter the full shared UID, and use **Test shared-UID kill as shell**. Verify that B's process remains alive and look for `preserved non-hidden process during shared-UID kill` in system_server. The shell route is necessary because `killUid` requires `KILL_UID`; an ordinary-app call can reach the hook but may be rejected by the framework before ProcessList runs.\n7. Run the recent-task test only after creating a recent task for A. Use **Test recent tasks as shell (root required)** if the ordinary-app call is denied. The helper starts as shell UID 2000 and should have the platform task-visibility permission. The root grant is used only to launch that shell-UID process; the Binder request itself is not made as root.

## Build

```sh
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Target

Initially designed for the Moto G22 running Android 12 (API 31). No root permission is requested by the app. Hidden-API access is attempted at runtime; OEM restrictions may prevent reflective Binder access, in which case the log will show the failure instead of claiming a test passed.
