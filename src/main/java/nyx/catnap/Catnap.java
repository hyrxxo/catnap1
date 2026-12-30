package nyx.catnap;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.relauncher.Side;

@Mod(modid = Catnap.MODID, name = "Catnap", version = Catnap.VERSION,
        acceptedMinecraftVersions = "[1.7.10]", acceptableRemoteVersions = "*")
public class Catnap {
    public static final String MODID = "catnap";
    public static final String VERSION = "1.2.0";

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (event.getSide() != Side.CLIENT) return;
        if (!System.getProperty("os.name", "").startsWith("Windows")) return;
        ClientSleep.start();
    }
}
