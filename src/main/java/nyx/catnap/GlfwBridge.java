package nyx.catnap;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWWindowCloseCallbackI;

/** Only loaded when LWJGL 3 (lwjgl3ify, Java 17+ pack) is present. */
final class GlfwBridge {

    private static long window;
    private static GLFWWindowCloseCallbackI keepAlive;
    private static volatile boolean closeAsked;
    private static volatile boolean allowClose;

    static boolean init() {
        window = GLFW.glfwGetCurrentContext();
        if (window == 0L) return false;
        keepAlive = w -> {
            if (allowClose) return;
            GLFW.glfwSetWindowShouldClose(w, false);
            closeAsked = true;
        };
        GLFW.glfwSetWindowCloseCallback(window, keepAlive);
        return true;
    }

    static boolean takeCloseAsked() {
        boolean v = closeAsked;
        closeAsked = false;
        return v;
    }

    static void allowClose() {
        allowClose = true;
    }

    static boolean isMinimized() {
        return GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE;
    }

    static void hide() {
        GLFW.glfwHideWindow(window);
    }

    static void iconify() {
        GLFW.glfwIconifyWindow(window);
    }

    static void show() {
        GLFW.glfwShowWindow(window);
        GLFW.glfwRestoreWindow(window);
        GLFW.glfwFocusWindow(window);
    }
}
