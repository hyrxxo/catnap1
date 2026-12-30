package nyx.catnap;

import java.io.File;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.Display;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Client only. Never touched on a dedicated server. */
public final class ClientSleep {

    private static final long TRIM_EVERY_MS = 60_000L;
    private static ClientSleep instance;
    private static volatile boolean closing;
    private static java.lang.reflect.Field runningField;
    private static final String SCRIPT = String.join(
        "\n",
        "param([int]$ProcId)",
        "Add-Type @\"",
        "using System;",
        "using System.Runtime.InteropServices;",
        "public static class N {",
        "  [DllImport(\"psapi.dll\")] public static extern bool EmptyWorkingSet(IntPtr h);",
        "}",
        "\"@",
        "$p = [Diagnostics.Process]::GetProcessById($ProcId)",
        "while (($line = [Console]::In.ReadLine()) -ne $null) {",
        "  switch ($line.Trim()) {",
        "    'sleep' { $p.PriorityClass = 'BelowNormal'; [void][N]::EmptyWorkingSet($p.Handle) }",
        "    'trim'  { [void][N]::EmptyWorkingSet($p.Handle) }",
        "    'wake'  { $p.PriorityClass = 'Normal' }",
        "  }",
        "}");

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
        s.launchHelper();
        instance = s;
        FMLCommonHandler.instance().bus().register(s);
        MinecraftForge.EVENT_BUS.register(s);
        Runtime.getRuntime().addShutdownHook(new Thread(s::stop, "catnap-stop"));
        System.out.println("[Catnap] started, helper " + (s.cmd != null ? "running" : "NOT running"));
    }

    static void closeNow() {
        closing = true;
        try {
            if (instance != null && instance.bridge) WindowBridge.allowClose();
        } catch (Throwable ignored) {}
        Minecraft.getMinecraft().shutdown();
    }

    static void hideNow() {
        ClientSleep s = instance;
        if (s == null || !s.bridge) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            final boolean[] trayOk = { false };
            Thread tray = new Thread(() -> trayOk[0] = TrayBridge.add(s), "catnap-tray");
            tray.setDaemon(true);
            tray.start();
            tray.join(3000L);
            System.out.println("[Catnap] hide: tray " + (trayOk[0] ? "ready" : "unavailable, minimizing instead"));
            if (trayOk[0]) {
                WindowBridge.hide();
                s.hidden = true;
            } else {
                WindowBridge.iconify();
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
            Files.write(script.toPath(), SCRIPT.getBytes("UTF-8"));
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
            e.printStackTrace();
            return false;
        }
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        guardQuit(mc);
        if (!bridgeTried) {
            bridgeTried = true;
            try {
                bridge = WindowBridge.init();
                System.out.println("[Catnap] close prompt " + (bridge ? "active" : "unavailable"));
            } catch (Throwable t) {
                System.err.println("[Catnap] SDL window hook not available, minimize-sleep only: " + t);
            }
        }
        boolean minimized;
        if (bridge) {
            try {
                handleBridge(mc);
                minimized = WindowBridge.isMinimized();
            } catch (Throwable t) {
                bridge = false;
                System.err.println("[Catnap] window bridge failed: " + t);
                minimized = false;
            }
        } else {
            minimized = Display.isCreated() && !Display.isVisible();
        }
        updateSleep(hidden || minimized);
    }

    private void guardQuit(Minecraft mc) {
        try {
            if (runningField == null) {
                for (String n : new String[] { "field_71425_J", "running" }) {
                    try {
                        runningField = Minecraft.class.getDeclaredField(n);
                        runningField.setAccessible(true);
                        System.out.println("[Catnap] quit guard on field " + n);
                        break;
                    } catch (NoSuchFieldException ignored) {}
                }
                if (runningField == null) runningField = Minecraft.class.getDeclaredField("__none__");
            }
            if (!closing && !runningField.getBoolean(mc)) {
                runningField.setBoolean(mc, true);
                if (!(mc.currentScreen instanceof AskScreen)) mc.displayGuiScreen(new AskScreen());
            }
        } catch (Throwable t) {
            if (!guardFailed) {
                guardFailed = true;
                System.err.println("[Catnap] quit guard unavailable: " + t);
            }
        }
    }

    private boolean guardFailed;

    @SubscribeEvent
    public void onButton(GuiScreenEvent.ActionPerformedEvent.Pre e) {
        if (!bridge || e.button == null || e.gui instanceof AskScreen) return;
        if (I18n.format("menu.quit").equals(e.button.displayString)) {
            e.setCanceled(true);
            Minecraft.getMinecraft().displayGuiScreen(new AskScreen());
        }
    }

    @SubscribeEvent
    public void onRender(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !asleep) return;
        try {
            Thread.sleep(hidden ? 200L : 100L);
        } catch (InterruptedException ignored) {}
    }

    private void handleBridge(Minecraft mc) throws Exception {
        if (wakeRequested) {
            wakeRequested = false;
            if (hidden) {
                hidden = false;
                TrayBridge.remove();
                WindowBridge.show();
            }
        }
        if (quitRequested) {
            quitRequested = false;
            TrayBridge.remove();
            closeNow();
            return;
        }
        if (WindowBridge.takeCloseAsked() && !(mc.currentScreen instanceof AskScreen)) {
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
        if (cmd == null) return;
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
