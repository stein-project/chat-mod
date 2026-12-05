/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import java.util.List;

/**
 * Keeps a stacked message's repeat count ("(x3)") on the same row as the message's last word: when
 * the game's wrapping leaves the count (or a piece of it) alone on the last row, the message is
 * wrapped again with a line break before its last word, so the word goes down with the count. Only
 * for Chat's own messages with a count; asked by {@code mixin.SplitTextMixin} each time the chat
 * wraps a message (when it arrives, and when the chat's width changes), so the break follows the
 * width.
 */
public final class CountWrap {

    private CountWrap() {}

    /**
     * The message to wrap again, or null to keep the rows.
     *
     * @param message the message being wrapped
     * @param rows the game's rows for it
     */
    public static IChatComponent rewrap(IChatComponent message, List<IChatComponent> rows) {
        if (!(message instanceof Line line) || line.count == null || rows.size() < 2) {
            return null;
        }
        // the count alone on the last row, or cut in two ("... (" and "x2)"): the game breaks a
        // part without a space where it runs out of room
        String last = plain(rows.get(rows.size() - 1));
        if (last.isEmpty() || !plain(line.count).endsWith(last)) {
            return null; // the count shares its row with words already
        }
        // the parts before the count, flat, each with its own resolved style
        IChatComponent out = new ChatComponentText("");
        int breakPart = -1;
        int breakAt = -1;
        int index = 0;
        for (IChatComponent sibling : line.getSiblings()) {
            if (sibling == line.count) {
                continue;
            }
            for (IChatComponent part : sibling) {
                String text = part.getUnformattedTextForChat();
                ChatComponentText piece = new ChatComponentText(text);
                piece.setChatStyle(part.getChatStyle().createDeepCopy());
                out.appendSibling(piece);
                int space = lastBreak(text);
                if (space >= 0) {
                    breakPart = index;
                    breakAt = space;
                }
                index++;
            }
        }
        if (breakPart < 0 || endsWithBreak(out)) {
            // one long word: nothing to take down with the count; or the message ends with a line
            // break of its own, so the count's row is there anyway and a break adds one more
            return null;
        }
        IChatComponent piece = out.getSiblings().get(breakPart);
        String text = piece.getUnformattedTextForChat();
        ChatComponentText broken =
                new ChatComponentText(
                        text.substring(0, breakAt) + "\n" + text.substring(breakAt + 1));
        broken.setChatStyle(piece.getChatStyle());
        out.getSiblings().set(breakPart, broken);
        ChatComponentText count = new ChatComponentText(line.count.getUnformattedTextForChat());
        count.setChatStyle(line.count.getChatStyle().createDeepCopy());
        out.appendSibling(count);
        return out;
    }

    /** Does the text end with a line break (spaces after it aside)? */
    private static boolean endsWithBreak(IChatComponent flat) {
        List<IChatComponent> parts = flat.getSiblings();
        for (int p = parts.size() - 1; p >= 0; p--) {
            String text = parts.get(p).getUnformattedTextForChat();
            for (int i = text.length() - 1; i >= 0; i--) {
                char ch = text.charAt(i);
                if (ch == '\n') {
                    return true;
                }
                if (i > 0 && text.charAt(i - 1) == '§') {
                    i--; // a color code
                } else if (ch != ' ') {
                    return false;
                }
            }
        }
        return false;
    }

    /** The last space followed by a word in the text, or -1. */
    private static int lastBreak(String text) {
        for (int i = text.length() - 2; i >= 0; i--) {
            if (text.charAt(i) == ' ' && text.charAt(i + 1) != ' ') {
                return i;
            }
        }
        return -1;
    }

    private static String plain(IChatComponent c) {
        String s = EnumChatFormatting.getTextWithoutFormattingCodes(c.getUnformattedText());
        return s == null ? "" : s.trim();
    }
}
