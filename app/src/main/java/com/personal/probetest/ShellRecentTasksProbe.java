package com.personal.probetest;

import android.content.ComponentName;
import android.os.IBinder;
import android.os.Process;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Launched with app_process under shell UID (2000) so getRecentTasks is
 * authorized by the platform's shell permission grants. It never runs as UID 0.
 */
public final class ShellRecentTasksProbe {
    public static void main(String[] args) {
        String operation = args.length > 0 ? args[0] : "recentTasks";
        System.out.println("ShellBinderProbe callerUid=" + Process.myUid()
                + " operation=" + operation);
        try {
            exemptHiddenApi();
            if ("recentTasks".equals(operation)) {
                int userId = args.length > 1 ? Integer.parseInt(args[1]) : 0;
                Object result = invoke("activity_task",
                        "android.app.IActivityTaskManager$Stub",
                        "getRecentTasks", new Object[]{50, 0, userId});
                if (result == null) {
                    System.out.println("RESULT=null");
                    return;
                }
                Object listObject = result.getClass().getMethod("getList").invoke(result);
                if (!(listObject instanceof List)) {
                    System.out.println("UNEXPECTED_RESULT=" + listObject);
                    return;
                }
                System.out.println("RESULT_COUNT=" + ((List<?>) listObject).size());
                for (Object task : (List<?>) listObject) {
                    String pkg = packageOf(task);
                    if (pkg != null) System.out.println("TASK_PACKAGE=" + pkg);
                }
                return;
            }
            if ("killUid".equals(operation) || "killUidForPermissionChange".equals(operation)) {
                int uid = Integer.parseInt(args[1]);
                int appId = uid % 100000;
                int userId = uid / 100000;
                Object result = invoke("activity", "android.app.IActivityManager$Stub",
                        operation, new Object[]{appId, userId, "AppList Hider Probe"});
                System.out.println("KILL_CALL_RETURN=" + result);
                return;
            }
            throw new IllegalArgumentException("Unsupported operation: " + operation);
        } catch (Throwable error) {
            Throwable cause = error;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            System.out.println("ERROR=" + cause.getClass().getName() + ": " + cause.getMessage());
            cause.printStackTrace(System.out);
        }
    }

    private static Object invoke(String serviceName, String stubName,
                                 String methodName, Object[] args) throws Exception {
        Class<?> manager = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) manager.getMethod("getService", String.class)
                .invoke(null, serviceName);
        if (binder == null) throw new IllegalStateException(serviceName + " service unavailable");
        Class<?> stub = Class.forName(stubName);
        Class<?> binderType = Class.forName("android.os.IBinder");
        Object service = stub.getMethod("asInterface", binderType).invoke(null, binder);
        Method target = null;
        for (Method method : service.getClass().getMethods()) {
            if (!method.getName().equals(methodName)
                    || method.getParameterTypes().length != args.length) continue;
            Class<?>[] types = method.getParameterTypes();
            boolean match = true;
            for (int i = 0; i < types.length; i++) {
                if (args[i] == null || !types[i].isInstance(args[i])
                        && !(types[i] == int.class && args[i] instanceof Integer)) {
                    match = false;
                    break;
                }
            }
            if (match) { target = method; break; }
        }
        if (target == null) throw new NoSuchMethodException(stubName + "." + methodName);
        target.setAccessible(true);
        return target.invoke(service, args);
    }

    private static String packageOf(Object task) {
        for (String name : new String[]{"realActivity", "topActivity", "baseActivity", "origActivity"}) {
            try {
                Object value = task.getClass().getField(name).get(task);
                if (value instanceof ComponentName) return ((ComponentName) value).getPackageName();
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static void exemptHiddenApi() throws Exception {
        Class<?> vmRuntime = Class.forName("dalvik.system.VMRuntime");
        Method getRuntime = vmRuntime.getDeclaredMethod("getRuntime");
        getRuntime.setAccessible(true);
        Object runtime = getRuntime.invoke(null);
        Method exemptions = vmRuntime.getDeclaredMethod("setHiddenApiExemptions", String[].class);
        exemptions.setAccessible(true);
        exemptions.invoke(runtime, (Object) new String[]{"L"});
    }
}
