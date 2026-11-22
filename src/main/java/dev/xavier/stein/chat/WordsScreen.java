/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.Render;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

/**
 * Adds a word (or a regular expression) to the mentions: type it and press Enter or Add. The list,
 * where a click removes one, is on Chat's Panel page.
 */
final class WordsScreen extends GuiScreen {

    private static final int ADD = 0;
    private static final int DONE = 1;

    private final GuiScreen parent;
    private final SteinChat mod;
    private GuiTextField field;
    private String added = "";

    WordsScreen(Object parent, SteinChat mod) {
        this.parent = parent instanceof GuiScreen s ? s : null;
        this.mod = mod;
    }

    @Override
    public void initGui() {
        field = new GuiTextField(0, fontRendererObj, width / 2 - 100, height / 2 - 10, 200, 20);
        field.setMaxStringLength(100);
        field.setFocused(true);
        buttonList.clear();
        int y = height / 2 + 20;
        buttonList.add(new GuiButton(ADD, width / 2 - 100, y, 98, 20, Lang.tr("steinchat.add")));
        buttonList.add(new GuiButton(DONE, width / 2 + 2, y, 98, 20, Lang.tr("gui.done")));
    }

    private void add() {
        String w = field.getText().trim();
        ChatConfig c = mod.config();
        if (!w.isEmpty() && !c.mentionWords.contains(w)) {
            c.mentionWords.add(w);
            mod.save();
            added = w;
        }
        field.setText("");
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ADD) {
            add();
        } else if (button.id == DONE) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            mc.displayGuiScreen(parent);
        } else if (keyCode == 28 || keyCode == 156) {
            add();
        } else {
            field.textboxKeyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        field.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void updateScreen() {
        field.updateCursorCounter();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        String title = Lang.tr("steinchat.words.title");
        Render.text(title, (width - Render.textWidth(title)) / 2f, height / 2f - 40, -1, true);
        if (!added.isEmpty()) {
            String done = "§a" + Lang.tr("steinchat.words.added", added);
            Render.text(done, (width - Render.textWidth(done)) / 2f, height / 2f + 48, -1, true);
        }
        field.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
