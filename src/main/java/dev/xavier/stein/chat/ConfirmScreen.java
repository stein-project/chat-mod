/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Chat;
import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.Render;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.util.List;

/**
 * Safe chat clicks: a text in the chat that runs a command, clicked, first shows the command here.
 * Run sends it as the click would have; Cancel (or Esc) goes back to the chat without sending.
 */
final class ConfirmScreen extends GuiScreen {

    private static final int RUN = 0;
    private static final int CANCEL = 1;

    private final GuiScreen parent;
    private final Object text;
    private final String command;

    ConfirmScreen(Object parent, Object text, String command) {
        this.parent = parent instanceof GuiScreen s ? s : null;
        this.text = text;
        this.command = command;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int y = height / 2 + 30;
        buttonList.add(new GuiButton(RUN, width / 2 - 104, y, 100, 20, Lang.tr("steinchat.run")));
        buttonList.add(
                new GuiButton(CANCEL, width / 2 + 4, y, 100, 20, Lang.tr("steinchat.cancel")));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == RUN) {
            mc.displayGuiScreen(parent);
            if (parent != null) {
                Chat.runClick(parent, text);
            }
        } else if (button.id == CANCEL) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        String title = Lang.tr("steinchat.confirm.title");
        Render.text(title, (width - Render.textWidth(title)) / 2f, height / 2f - 40, -1, true);
        List<String> lines = Render.wrap("§e" + command, Math.min(width - 40, 360));
        float y = height / 2f - 20;
        for (int i = 0; i < lines.size() && i < 4; i++) {
            String line = lines.get(i);
            Render.text(line, (width - Render.textWidth(line)) / 2f, y, -1, true);
            y += 11;
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
