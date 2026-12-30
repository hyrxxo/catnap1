package nyx.catnap;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;

import org.lwjgl.opengl.Display;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Client only. Never touched on a dedicated server. */
public final class ClientSleep {

    private static final long TRIM_EVERY_MS = 60_000L;
    private static ClientSleep instance;

    volatile boolean wakeRequested;
    volatile boolean quitRequested;

    private Process helper;
    private OutputStream cmd;
    private boolean asleep;
    private boolean hidden;
    private boolean bridge;
    private boolean bridgeTried;
    private long lastTrim;

    static void start() {
        ClientSleep s = new ClientSleep();
        if (s.launchHelper()) {
            instance = s;
            FMLCommonHandler.instance().bus().register(s);
            Runtime.getRuntime().addShutdownHook(new Thread(s::stop, "catnap-stop"));
        }
    }

    static void closeNow() {
        try {
            if (instance != null && instance.bridge) GlfwBridge.allowClose();
        } catch (Throwable ignored) {}
        Minecraft.getMinecraft().shutdown();
    }

    static void hideNow() {
        ClientSleep s = instance;
        if (s == null || !s.bridge) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (TrayBridge.add(s)) {
                GlfwBridge.hide();
                s.hidden = true;
            } else {
                GlfwBridge.iconify();
            }
            if (mc.theWorld != null) mc.displayGuiScreen(new GuiIngameMenu());
        } catch (Throwable t) {
            System.err.println("[Catnap] hide failed: " + t);
        }
    }

    private boolean launchHelper() {
        try {
            String pid = ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
            File script = File.createTempFile("catnap-", ".ps1");
            script.deleteOnExit();
            try (InputStream in = ClientSleep.class.getResourceAsStream("/catnap.ps1")) {
                Files.copy(in, script.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            helper = new ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-WindowStyle",
                "Hidden",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                script.getAbsolutePath(),
                pid).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.to(new File(System.getProperty("java.io.tmpdir"), "catnap.log")))
                    .start();
            cmd = helper.getOutputStream();
            return true;
        } catch (Exception e) {
            System.err.println("[Catnap] helper failed to start: " + e);
            return false;
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || cmd == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!bridgeTried) {
            bridgeTried = true;
            try {
                bridge = GlfwBridge.init();
                System.out.println("[Catnap] GLFW close prompt " + (bridge ? "active" : "unavailable"));
            } catch (Throwable t) {
                System.err.println("[Catnap] GLFW not available, minimize-sleep only: " + t);
            }
        }
        boolean minimized;
        if (bridge) {
            try {
                handleBridge(mc);
                minimized = GlfwBridge.isMinimized();
            } catch (Throwable t) {
                bridge = false;
                System.err.println("[Catnap] GLFW bridge failed: " + t);
                minimized = false;
            }
        } else {
            minimized = Display.isCreated() && !Display.isVisible();
        }
        updateSleep(hidden || minimized);
    }

    @SubscribeEvent
    public void onRender(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !asleep) return;
        try {
            Thread.sleep(hidden ? 200L : 100L);
        } catch (InterruptedException ignored) {}
    }

    private void handleBridge(Minecraft mc) {
        if (wakeRequested) {
            wakeRequested = false;
            if (hidden) {
                hidden = false;
                TrayBridge.remove();
                GlfwBridge.show();
            }
        }
        if (quitRequested) {
            quitRequested = false;
            TrayBridge.remove();
            closeNow();
            return;
        }
        if (GlfwBridge.takeCloseAsked() && !(mc.currentScreen instanceof AskScreen)) {
            mc.displayGuiScreen(new AskScreen());
        }
    }

    private void updateSleep(boolean wantSleep) {
        long now = System.currentTimeMillis();
        if (wantSleep && !asleep) {
            send("sleep");
            asleep = true;
            lastTrim = now;
        } else if (!wantSleep && asleep) {
            send("wake");
            asleep = false;
        } else if (asleep && now - lastTrim > TRIM_EVERY_MS) {
            send("trim");
            lastTrim = now;
        }
    }

    private void send(String line) {
        try {
            cmd.write((line + "\n").getBytes("UTF-8"));
            cmd.flush();
        } catch (Exception ex) {
            cmd = null;
        }
    }

    private void stop() {
        TrayBridge.remove();
        if (helper != null) helper.destroy();
    }
}
