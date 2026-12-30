package nyx.catnap;

import java.awt.AWTException;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

/** Moon icon next to the clock. Click it to bring the game back. */
final class TrayBridge {

    private static TrayIcon icon;

    static boolean add(final ClientSleep owner) {
        try {
            System.setProperty("java.awt.headless", "false");
            if (GraphicsEnvironment.isHeadless() || !SystemTray.isSupported()) return false;
            if (icon == null) {
                icon = new TrayIcon(moon(), "Minecraft is sleeping - click to wake it");
                icon.setImageAutoSize(true);
                icon.addMouseListener(new MouseAdapter() {

                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (e.getButton() == MouseEvent.BUTTON1) owner.wakeRequested = true;
                    }
                });
                PopupMenu menu = new PopupMenu();
                MenuItem open = new MenuItem("Play Minecraft");
                open.addActionListener(a -> owner.wakeRequested = true);
                MenuItem close = new MenuItem("Close Minecraft");
                close.addActionListener(a -> owner.quitRequested = true);
                menu.add(open);
                menu.add(close);
                icon.setPopupMenu(menu);
            }
            SystemTray.getSystemTray().add(icon);
            return true;
        } catch (AWTException | RuntimeException | Error e) {
            System.err.println("[Catnap] no tray icon: " + e);
            return false;
        }
    }

    static void remove() {
        try {
            if (icon != null) SystemTray.getSystemTray().remove(icon);
        } catch (RuntimeException ignored) {}
    }

    private static Image moon() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(255, 214, 90));
        g.fillOval(3, 3, 26, 26);
        g.setComposite(AlphaComposite.Clear);
        g.fillOval(10, 0, 26, 26);
        g.dispose();
        return img;
    }
}
