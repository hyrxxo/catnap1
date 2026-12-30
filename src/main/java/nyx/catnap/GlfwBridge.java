package nyx.catnap;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * GLFW access by reflection. lwjgl3ify rewrites direct org.lwjgl references in mod bytecode, so class names are only
 * ever used as strings here.
 */
final class GlfwBridge {

    private static final int GLFW_ICONIFIED = 0x20002;

    private static Method getAttr;
    private static Method hideM;
    private static Method showM;
    private static Method restoreM;
    private static Method focusM;
    private static Method iconifyM;
    private static Method setClose;
    private static long window;
    private static Object keepAlive;
    private static volatile boolean closeAsked;
    private static volatile boolean allowClose;

    static boolean init() throws Exception {
        ClassLoader cl = GlfwBridge.class.getClassLoader();
        Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW", true, cl);
        Class<?> cbI = Class.forName("org.lwjgl.glfw.GLFWWindowCloseCallbackI", true, cl);
        window = (Long) glfw.getMethod("glfwGetCurrentContext")
            .invoke(null);
        if (window == 0L) return false;
        getAttr = glfw.getMethod("glfwGetWindowAttrib", long.class, int.class);
        hideM = glfw.getMethod("glfwHideWindow", long.class);
        showM = glfw.getMethod("glfwShowWindow", long.class);
        restoreM = glfw.getMethod("glfwRestoreWindow", long.class);
        focusM = glfw.getMethod("glfwFocusWindow", long.class);
        iconifyM = glfw.getMethod("glfwIconifyWindow", long.class);
        setClose = glfw.getMethod("glfwSetWindowShouldClose", long.class, boolean.class);
        Method setCb = glfw.getMethod("glfwSetWindowCloseCallback", long.class, cbI);
        final Method invokeDefault = InvocationHandler.class
            .getMethod("invokeDefault", Object.class, Method.class, Object[].class);
        keepAlive = Proxy.newProxyInstance(cbI.getClassLoader(), new Class<?>[] { cbI }, (proxy, m, args) -> {
            String n = m.getName();
            if (m.getDeclaringClass() == Object.class) {
                if (n.equals("hashCode")) return System.identityHashCode(proxy);
                if (n.equals("equals")) return proxy == args[0];
                return "CatnapCloseCallback";
            }
            if (n.equals("invoke") && args != null && args.length == 1) {
                onClose((Long) args[0]);
                return null;
            }
            if (m.isDefault()) {
                try {
                    return invokeDefault.invoke(null, proxy, m, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
            return null;
        });
        setCb.invoke(null, window, keepAlive);
        return true;
    }

    private static void onClose(long w) {
        if (allowClose) return;
        try {
            setClose.invoke(null, w, false);
        } catch (Exception e) {
            System.err.println("[Catnap] could not cancel close: " + e);
        }
        closeAsked = true;
    }

    static boolean takeCloseAsked() {
        boolean v = closeAsked;
        closeAsked = false;
        return v;
    }

    static void allowClose() {
        allowClose = true;
    }

    static boolean isMinimized() throws Exception {
        return ((Integer) getAttr.invoke(null, window, GLFW_ICONIFIED)) == 1;
    }

    static void hide() throws Exception {
        hideM.invoke(null, window);
    }

    static void iconify() throws Exception {
        iconifyM.invoke(null, window);
    }

    static void show() throws Exception {
        showM.invoke(null, window);
        restoreM.invoke(null, window);
        focusM.invoke(null, window);
    }
}
