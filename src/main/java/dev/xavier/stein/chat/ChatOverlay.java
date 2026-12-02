/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Chat;
import dev.xavier.stein.loader.api.Keys;
import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.Render;
import dev.xavier.stein.loader.api.Screens;
import dev.xavier.stein.loader.api.helpers.ChatText;

import java.util.Locale;

/**
 * What Chat adds to the open chat: the search field (and Ctrl+F), the copy button and the time next
 * to the message under the mouse, the line saying what a click on a text does, the right-click menu
 * (copy, not a mention) and Shift+Enter.
 *
 * <p>The search filters the chat itself ({@link SteinChat#filter}) by the messages' plain text,
 * ignoring case; it ends when the chat closes.
 */
final class ChatOverlay {

    private static final int FIELD_W = 120;
    private static final int FIELD_H = 12;

    /** Above the input bar (GuiChat draws it from height - 14 to height - 2). */
    private static final int ROW_ABOVE_INPUT = 28;

    private static final int KEY_BACK = 14;
    private static final int KEY_NUMPAD_ENTER = 156;

    /** The copy button's size, in chat units. */
    private static final int ICON = 8;

    /** Room between the chat's box and the first thing after it (copy button or time). */
    private static final int ICON_GAP = 4;

    /** Room between the copy button and the time, and around the time inside its background. */
    private static final int PAD = 2;

    /** The right-click menu's rows. */
    private static final int MENU_ROW = 12;

    private static final int MENU_COPY = 0;
    private static final int MENU_NOT_MENTION = 1;

    private final SteinChat mod;

    private final StringBuilder query = new StringBuilder();
    private String applied = "";
    private boolean focused;

    /** The message under the mouse this frame, and the one the buttons were drawn for. */
    private Object hovered;

    private Object drawnFor;
    private int mouseX;
    private int mouseY;
    private int width;
    private int height;

    /** The right-click menu: the message it is for (null: closed), where, and its items. */
    private Object menuFor;

    private int menuX;
    private int menuY;
    private int menuW;
    private final int[] menuItems = new int[2];
    private int menuCount;

    ChatOverlay(SteinChat mod) {
        this.mod = mod;
    }

    // ---- drawing ----

    /** After the chat screen drew itself. */
    void afterDraw(Object screen, int mx, int my) {
        ChatConfig c = mod.config();
        mouseX = mx;
        mouseY = my;
        width = Screens.width(screen);
        height = Screens.height(screen);
        hovered = c.copyButton || hoverStamps(c) ? Chat.hoveredMessage() : null;
        drawnFor = null; // this frame's rows were drawn already (the HUD comes first)
        int y = height - ROW_ABOVE_INPUT;
        if (c.search) {
            drawField(width - FIELD_W - 2, y);
        }
        if (c.clickHint) { // safe clicks only asks before running; it never shows this line
            String hint = hint(Chat.hoveredText());
            if (!hint.isEmpty()) {
                int max = width - (c.search ? FIELD_W + 10 : 6);
                hint = Render.trim(hint, max - 4);
                Render.rect(2, y, Render.textWidth(hint) + 4, FIELD_H, 0xA0000000);
                Render.text(hint, 4, y + 2, 0xFFFFFFFF, true);
            }
        }
        if (menuFor != null) {
            drawMenu();
        }
    }

    private void drawField(int x, int y) {
        Render.rect(x, y, FIELD_W, FIELD_H, focused ? 0xC0000000 : 0x80000000);
        Render.rectOutline(x, y, FIELD_W, FIELD_H, 1, focused ? 0xFFA0A0A0 : 0x60FFFFFF);
        String text;
        if (query.length() == 0 && !focused) {
            text = "§7" + Lang.tr("steinchat.search.placeholder");
        } else {
            boolean caret = focused && (System.currentTimeMillis() / 500) % 2 == 0;
            text = Render.trim(query.toString(), FIELD_W - 10) + (caret ? "_" : "");
        }
        Render.text(text, x + 3, y + 2, 0xFFFFFFFF, true);
    }

    /** What a click on the text does, as one line; "" if nothing. */
    private static String hint(Object text) {
        if (text == null) {
            return "";
        }
        String value = ChatText.clickValue(text);
        return switch (ChatText.clickAction(text)) {
            case "run_command" -> Lang.tr("steinchat.hint.run", value);
            case "suggest_command" -> Lang.tr("steinchat.hint.suggest", value);
            case "open_url" -> Lang.tr("steinchat.hint.url", value);
            case "open_file" -> Lang.tr("steinchat.hint.file", value);
            default -> "";
        };
    }

    private static boolean hoverStamps(ChatConfig c) {
        return c.timestamps && c.stampMode == ChatConfig.STAMP_HOVER;
    }

    /** A chat row was drawn: the buttons on the bottom row of the message under the mouse. */
    void row(Object message, int x, int y, int rowWidth) {
        if (message != hovered || message == drawnFor || !Chat.isOpen()) {
            return;
        }
        drawnFor = message;
        ChatConfig c = mod.config();
        // past the chat's box (never over the text, however long the row), with room from it
        int at = x + rowWidth + ICON_GAP;
        if (c.copyButton) {
            boolean over = overCopy(rowWidth);
            int color = over ? 0xFFFFFFFF : 0xFFA0A0A0;
            Render.rect(at - 1, y - 1, ICON + 2, ICON + 1, 0x90000000);
            Render.rectOutline(at + 2, y, ICON - 3, ICON - 3, 1, color);
            Render.rectOutline(at, y + 2, ICON - 3, ICON - 3, 1, color);
            at += ICON + 1 + PAD;
        }
        if (hoverStamps(c)) {
            long time = Chat.messageTime(message);
            if (time > 0) {
                String text = Stamps.time(time, c);
                Render.rect(at - 1, y - 1, Render.textWidth(text) + 2 * PAD, ICON + 1, 0x90000000);
                Render.text("§7" + text, at - 1 + PAD, y, 0xFFFFFFFF, true);
            }
        }
    }

    private static boolean overCopy(int rowWidth) {
        int col = Chat.hoveredColumn();
        return col >= rowWidth + ICON_GAP - 1 && col <= rowWidth + ICON_GAP + ICON + 1;
    }

    // ---- the right-click menu ----

    private void openMenu(Object message, boolean copy, boolean notMention) {
        menuCount = 0;
        if (copy) {
            menuItems[menuCount++] = MENU_COPY;
        }
        if (notMention) {
            menuItems[menuCount++] = MENU_NOT_MENTION;
        }
        menuW = 0;
        for (int i = 0; i < menuCount; i++) {
            menuW = Math.max(menuW, Render.textWidth(itemText(menuItems[i])) + 10);
        }
        menuFor = message;
        menuX = Math.max(0, Math.min(mouseX, width - menuW - 1));
        menuY = Math.max(0, Math.min(mouseY, height - menuCount * MENU_ROW - 1));
    }

    private static String itemText(int item) {
        return Lang.tr(item == MENU_COPY ? "steinchat.menu.copy" : "steinchat.menu.notMention");
    }

    private void drawMenu() {
        int h = menuCount * MENU_ROW;
        Render.rect(menuX, menuY, menuW, h + 2, 0xE0101018);
        Render.rectOutline(menuX, menuY, menuW, h + 2, 1, 0x60FFFFFF);
        int over = menuItemAt(mouseX, mouseY);
        for (int i = 0; i < menuCount; i++) {
            int y = menuY + 1 + i * MENU_ROW;
            if (i == over) {
                Render.rect(menuX + 1, y, menuW - 2, MENU_ROW, 0x40FFFFFF);
            }
            Render.text(itemText(menuItems[i]), menuX + 5, y + 2, 0xFFFFFFFF, true);
        }
    }

    /** The menu row under this point, or -1. */
    private int menuItemAt(int x, int y) {
        if (x < menuX || x >= menuX + menuW || y < menuY + 1) {
            return -1;
        }
        int i = (y - menuY - 1) / MENU_ROW;
        return i < menuCount ? i : -1;
    }

    /** A click while the menu is open: true when it was on the menu (the chat does not get it). */
    private boolean menuClick(int button) {
        int i = menuItemAt(mouseX, mouseY);
        Object message = menuFor;
        menuFor = null;
        if (i < 0) {
            return false;
        }
        if (button == 0) {
            if (menuItems[i] == MENU_COPY) {
                mod.copy(message);
            } else if (message instanceof Line line) {
                mod.notMention(line);
            }
        }
        return true;
    }

    // ---- input ----

    /** A key on the chat screen; true keeps it from the input field. */
    boolean key(char ch, int key) {
        ChatConfig c = mod.config();
        if (c.search) {
            if (key == Keys.KEY_F && Keys.isCtrlDown()) {
                focused = !focused;
                return true;
            }
            if (focused) {
                searchKey(ch, key);
                return true;
            }
        }
        if (c.shiftEnter
                && (key == Keys.KEY_RETURN || key == KEY_NUMPAD_ENTER)
                && Keys.isShiftDown()) {
            Chat.submitInput(true);
            return true;
        }
        return false;
    }

    private void searchKey(char ch, int key) {
        if (key == Keys.KEY_ESCAPE) {
            if (query.length() > 0) {
                query.setLength(0);
            } else {
                focused = false;
            }
        } else if (key == Keys.KEY_RETURN || key == KEY_NUMPAD_ENTER) {
            focused = false;
        } else if (key == KEY_BACK) {
            if (query.length() > 0) {
                query.setLength(query.length() - 1);
            }
        } else if (ch >= ' ' && ch != 127 && ch != '§' && query.length() < 64) {
            query.append(ch);
        }
        applyFilter();
    }

    private void applyFilter() {
        String q = query.toString().trim().toLowerCase(Locale.ROOT);
        if (q.equals(applied)) {
            return;
        }
        applied = q;
        mod.filter();
    }

    /** The search, in lower case; "" for none. */
    String query() {
        return applied;
    }

    /**
     * A mouse event on the chat screen; true keeps it from the screen.
     *
     * @param button the event's button (-1 for a move or the wheel)
     * @param down whether the button went down
     */
    boolean mouse(int button, boolean down) {
        if (!down || button < 0) {
            return false;
        }
        if (menuFor != null) {
            return menuClick(button);
        }
        ChatConfig c = mod.config();
        if (button == 1) {
            Object message = Chat.hoveredMessage();
            boolean mention = message instanceof Line l && l.mention;
            if (message != null && (c.rightClickMenu || mention)) {
                openMenu(message, c.rightClickMenu, mention);
                return true;
            }
            return false;
        }
        if (button != 0) {
            return false;
        }
        if (c.search) {
            int x = width - FIELD_W - 2;
            int y = height - ROW_ABOVE_INPUT;
            boolean inside =
                    mouseX >= x && mouseX < x + FIELD_W && mouseY >= y && mouseY < y + FIELD_H;
            if (inside) {
                focused = true;
                return true;
            }
            focused = false;
        }
        if (c.copyButton) {
            Object message = Chat.hoveredMessage();
            if (message != null && overCopy(Chat.rowWidth())) {
                mod.copy(message);
                return true;
            }
        }
        return false;
    }

    /** The chat closed: the search ends and the chat shows everything again. */
    void closed() {
        focused = false;
        query.setLength(0);
        applyFilter();
        hovered = null;
        menuFor = null;
    }

    /** Is a search filtering the chat? */
    boolean searching() {
        return !applied.isEmpty() || focused;
    }
}
