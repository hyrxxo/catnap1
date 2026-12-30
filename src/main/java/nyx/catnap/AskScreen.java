package nyx.catnap;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public final class AskScreen extends GuiScreen {

    @Override
    public void initGui() {
        this.buttonList.clear();
        int x = this.width / 2 - 100;
        int y = this.height / 2 - 20;
        this.buttonList.add(new GuiButton(0, x, y, 200, 20, "Close Minecraft"));
        this.buttonList.add(new GuiButton(1, x, y + 24, 200, 20, "Hide it (wake from the moon icon)"));
        this.buttonList.add(new GuiButton(2, x, y + 48, 200, 20, "Keep playing"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            ClientSleep.closeNow();
        } else if (button.id == 1) {
            this.mc.displayGuiScreen(null);
            ClientSleep.hideNow();
        } else {
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRendererObj, "Close or hide Minecraft?", this.width / 2, this.height / 2 - 50, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return true;
    }
}
