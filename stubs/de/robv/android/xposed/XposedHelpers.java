package de.robv.android.xposed;

public final class XposedHelpers {
    public static Class<?> findClass(String className, ClassLoader classLoader) { return null; }
    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) { return null; }
    public static XC_MethodHook.Unhook findAndHookConstructor(Class<?> clazz, Object... parameterTypesAndCallback) { return null; }
    public static void setFloatField(Object obj, String fieldName, float value) {}
    public static void setLongField(Object obj, String fieldName, long value) {}
    public static float getFloatField(Object obj, String fieldName) { return 0f; }
    public static Object getObjectField(Object obj, String fieldName) { return null; }
    public static int getStaticIntField(Class<?> clazz, String fieldName) { return 0; }
    public static Object getStaticObjectField(Class<?> clazz, String fieldName) { return null; }
    public static Object callMethod(Object obj, String methodName, Object... args) { return null; }
    public static Object callMethod(Object obj, String methodName, Class<?>[] parameterTypes, Object... args) { return null; }
}
