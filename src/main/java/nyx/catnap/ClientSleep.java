package nyx.catnap;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import org.lwjgl.opengl.Display;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Client only. Never touched on a dedicated server. */
public final class ClientSleep {
    private static final long TRIM_EVERY_MS = 60_000L;

    private Process helper;
    private OutputStream cmd;
    private boolean asleep;
    private long lastTrim;

    static void start() {
        ClientSleep s = new ClientSleep();
        if (s.launchHelper()) {
            FMLCommonHandler.instance().bus().register(s);
            Runtime.getRuntime().addShutdownHook(new Thread(s::stop, "catnap-stop"));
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
            helper = new ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden",
                    "-ExecutionPolicy", "Bypass", "-File", script.getAbsolutePath(), pid)
                    .redirectErrorStream(true)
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
        boolean hidden = Display.isCreated() && !Display.isVisible();
        long now = System.currentTimeMillis();
        if (hidden && !asleep) {
            send("sleep");
            asleep = true;
            lastTrim = now;
        } else if (!hidden && asleep) {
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
        if (helper != null) helper.destroy();
    }
}
