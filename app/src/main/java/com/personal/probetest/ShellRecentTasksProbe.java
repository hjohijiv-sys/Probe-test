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
        System.out.println("ShellRecentTasksProbe callerUid=" + Process.myUid());
        try {
            int userId = args.length > 0 ? Integer.parseInt(args[0]) : 0;
            exemptHiddenApi();
            Class<?> manager = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) manager.getMethod("getService", String.class)
                    .invoke(null, "activity_task");
            if (binder == null) throw new IllegalStateException("activity_task service unavailable");
            Class<?> stub = Class.forName("android.app.IActivityTaskManager$Stub");
            Class<?> binderType = Class.forName("android.os.IBinder");
            Object service = stub.getMethod("asInterface", binderType).invoke(null, binder);
            Method target = null;
            for (Method method : service.getClass().getMethods()) {
                if (!"getRecentTasks".equals(method.getName())
                        || method.getParameterTypes().length != 3) continue;
                Class<?>[] types = method.getParameterTypes();
                if (types[0] == int.class && types[1] == int.class && types[2] == int.class) {
                    target = method;
                    break;
                }
            }
            if (target == null) throw new NoSuchMethodException("IActivityTaskManager.getRecentTasks");
            Object result = target.invoke(service, 50, 0, userId);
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
        } catch (Throwable error) {
            Throwable cause = error;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            System.out.println("ERROR=" + cause.getClass().getName() + ": " + cause.getMessage());
            cause.printStackTrace(System.out);
        }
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
