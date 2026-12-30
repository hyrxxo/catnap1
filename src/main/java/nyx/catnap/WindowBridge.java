package nyx.catnap;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * SDL3 window access by reflection. lwjgl3ify 3.x creates the game window with SDL3 (not GLFW), and rewrites direct
 * org.lwjgl references in mod bytecode, so class names are only ever used as strings here.
 */
final class WindowBridge {

    private static final int SDL_EVENT_WINDOW_CLOSE_REQUESTED = 0x210;
    private static final int SDL_EVENT_QUIT = 0x100;
    private static final long SDL_WINDOW_MINIMIZED = 0x40L;

    private static Method getFlags;
    private static Method hideM;
    private static Method showM;
    private static Method restoreM;
    private static Method raiseM;
    private static Method minimizeM;
    private static Method memGetInt;
    private static long window;
    private static Object keepAlive;
    private static volatile boolean closeAsked;
    private static volatile boolean allowClose;

    private static Class<?> load(String name) throws ClassNotFoundException {
        ClassNotFoundException last = null;
        ClassLoader[] loaders = { WindowBridge.class.getClassLoader(), ClassLoader.getSystemClassLoader(),
            Thread.currentThread()
                .getContextClassLoader() };
        for (ClassLoader cl : loaders) {
            if (cl == null) continue;
            try {
                return Class.forName(name, true, cl);
            } catch (ClassNotFoundException e) {
                last = e;
            }
        }
        throw last;
    }

    private static Method find(Class<?> c, String name, int params) throws NoSuchMethodException {
        for (Method m : c.getMethods()) {
            if (m.getName()
                .equals(name) && m.getParameterCount() == params) return m;
        }
        throw new NoSuchMethodException(c.getName() + "." + name);
    }

    static boolean init() throws Exception {
        Class<?> video = load("org.lwjgl.sdl.SDLVideo");
        Class<?> events = load("org.lwjgl.sdl.SDLEvents");
        Class<?> filterI = load("org.lwjgl.sdl.SDL_EventFilterI");
        Class<?> mem = load("org.lwjgl.system.MemoryUtil");
        window = (Long) find(video, "SDL_GL_GetCurrentWindow", 0).invoke(null);
        if (window == 0L) return false;
        getFlags = find(video, "SDL_GetWindowFlags", 1);
        hideM = find(video, "SDL_HideWindow", 1);
        showM = find(video, "SDL_ShowWindow", 1);
        restoreM = find(video, "SDL_RestoreWindow", 1);
        raiseM = find(video, "SDL_RaiseWindow", 1);
        minimizeM = find(video, "SDL_MinimizeWindow", 1);
        memGetInt = mem.getMethod("memGetInt", long.class);
        Method setFilter = find(events, "SDL_SetEventFilter", 2);
        final Method invokeDefault = InvocationHandler.class
            .getMethod("invokeDefault", Object.class, Method.class, Object[].class);
        keepAlive = Proxy.newProxyInstance(filterI.getClassLoader(), new Class<?>[] { filterI }, (proxy, m, args) -> {
            String n = m.getName();
            if (m.getDeclaringClass() == Object.class) {
                if (n.equals("hashCode")) return System.identityHashCode(proxy);
                if (n.equals("equals")) return proxy == args[0];
                return "CatnapEventFilter";
            }
            if (n.equals("invoke") && args != null && args.length == 2) {
                return keep((Long) args[1]);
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
        setFilter.invoke(null, keepAlive, 0L);
        return true;
    }

    private static boolean keep(long event) {
        try {
            int type = (Integer) memGetInt.invoke(null, event);
            if ((type == SDL_EVENT_WINDOW_CLOSE_REQUESTED || type == SDL_EVENT_QUIT) && !allowClose) {
                closeAsked = true;
                return false;
            }
        } catch (Exception e) {
            System.err.println("[Catnap] event filter error: " + e);
        }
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

    static boolean isMinimized() throws Exception {
        return (((Long) getFlags.invoke(null, window)) & SDL_WINDOW_MINIMIZED) != 0L;
    }

    static void hide() throws Exception {
        hideM.invoke(null, window);
    }

    static void iconify() throws Exception {
        minimizeM.invoke(null, window);
    }

    static void show() throws Exception {
        showM.invoke(null, window);
        restoreM.invoke(null, window);
        raiseM.invoke(null, window);
    }
}
