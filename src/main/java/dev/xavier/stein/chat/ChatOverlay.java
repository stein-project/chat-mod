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

import net.minecraft.client.gui.GuiScreen;

import java.util.Locale;

/**
 * What Chat adds to the open chat: the search field (and Ctrl+F), the copy button and the time next
 * to the message under the mouse, the line saying what a click on a text does, and Shift+Enter.
 *
 * <p>The search filters the chat itself ({@link Chat#setFilter}) by the messages' plain text,
 * ignoring case; it ends when the chat closes.
 */
final class ChatOverlay {

    private static final int FIELD_W = 120;
    private static final int FIELD_H = 12;

    /** Above the input bar (GuiChat draws it from height - 14 to height - 2). */
    private static final int ROW_ABOVE_INPUT = 28;

    private static final int KEY_BACK = 14;
    private static final int KEY_NUMPAD_ENTER = 156;

    /** The copy button's size and gap after the row's box, in chat units. */
    private static final int ICON = 8;

    private static final int ICON_GAP = 2;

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
        if (c.clickHint || c.safeClicks) {
            String hint = hint(Chat.hoveredText());
            if (!hint.isEmpty()) {
                int max = width - (c.search ? FIELD_W + 10 : 6);
                hint = Render.trim(hint, max - 4);
                Render.rect(2, y, Render.textWidth(hint) + 4, FIELD_H, 0xA0000000);
                Render.text(hint, 4, y + 2, 0xFFFFFFFF, true);
            }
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
        int at = x + rowWidth + ICON_GAP;
        if (c.copyButton) {
            boolean over = overCopy(rowWidth);
            int color = over ? 0xFFFFFFFF : 0xFFA0A0A0;
            Render.rect(at - 1, y - 1, ICON + 2, ICON + 1, 0x90000000);
            Render.rectOutline(at + 2, y, ICON - 3, ICON - 3, 1, color);
            Render.rectOutline(at, y + 2, ICON - 3, ICON - 3, 1, color);
            at += ICON + ICON_GAP + 1;
        }
        if (hoverStamps(c)) {
            long time = Chat.messageTime(message);
            if (time > 0) {
                Render.text("§7" + Stamps.time(time, c), at, y, 0xFFFFFFFF, true);
            }
        }
    }

    private static boolean overCopy(int rowWidth) {
        int col = Chat.hoveredColumn();
        return col >= rowWidth && col <= rowWidth + ICON_GAP + ICON + 2;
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
        Chat.setFilter(
                q.isEmpty() ? null : m -> ChatText.plain(m).toLowerCase(Locale.ROOT).contains(q));
    }

    /**
     * A mouse event on the chat screen; true keeps it from the screen.
     *
     * @param button the event's button (-1 for a move or the wheel)
     * @param down whether the button went down
     */
    boolean mouse(int button, boolean down) {
        if (button != 0 || !down) {
            return false;
        }
        ChatConfig c = mod.config();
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
                GuiScreen.setClipboardString(ChatText.plain(message));
                Chat.actionBar(Lang.tr("steinchat.copied"));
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
    }

    /** Is a search filtering the chat? */
    boolean searching() {
        return !applied.isEmpty() || focused;
    }
}
