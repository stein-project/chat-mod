/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

/**
 * Takes the symbols servers put in messages (stars, swords, hearts, emoji, box drawing) out of a
 * message, keeping its colors, clicks and hovers. Only what is shown changes: copying and the saved
 * history keep the original.
 *
 * <p>What stays: letters and numbers of any language (accents included), punctuation (the
 * keyboard's, the Latin languages' own such as {@code ¿ ¡ « » º ª °}, quotes, dashes), currency
 * signs and spaces. Everything else is a symbol. A symbol between two words becomes a space, so
 * words never glue together, and repeated spaces become one; spaces at the ends go away. A space
 * left before closing punctuation by a removed symbol goes too ("Bob ⚔: hi" becomes "Bob: hi"),
 * while the message's own ("hi :)") stays. A message that would come out empty is kept.
 */
final class Symbols {

    private static final char CODE = '§';

    /** Across the parts of one message: a kept character was written, a space is pending. */
    private boolean any;

    private boolean gap;

    /** A symbol was removed in the pending gap. */
    private boolean symbolGap;

    private Symbols() {}

    /** Punctuation that closes what is before it: no space goes before it. */
    private static boolean closing(int cp) {
        return cp == ':' || cp == ';' || cp == ',' || cp == '.' || cp == '!' || cp == '?'
                || cp == ')' || cp == ']' || cp == '}';
    }

    /** Is this character kept? */
    static boolean kept(int cp) {
        if (cp > ' ' && cp < 0x7F) {
            return true; // the keyboard's letters, digits and punctuation
        }
        if (cp >= 0xA1 && cp <= 0xBF || Character.isLetterOrDigit(cp)) {
            return true; // Latin-1 punctuation and signs: ¡ ¿ « » ° º ª £ ...
        }
        return switch (Character.getType(cp)) {
            case Character.NON_SPACING_MARK,
                    Character.COMBINING_SPACING_MARK,
                    Character.CURRENCY_SYMBOL,
                    Character.DASH_PUNCTUATION,
                    Character.INITIAL_QUOTE_PUNCTUATION,
                    Character.FINAL_QUOTE_PUNCTUATION ->
                    true;
            // brackets and the rest of the punctuation of the alphabets, not the decorative
            // punctuation blocks servers use as icons (bullets, reference marks)
            case Character.START_PUNCTUATION,
                    Character.END_PUNCTUATION,
                    Character.OTHER_PUNCTUATION ->
                    cp < 0x2000 || cp == 0x2026 || cp >= 0x3000 && cp < 0x3040;
            default -> false;
        };
    }

    /**
     * The message without its symbols, as a new component of flat parts (each with its own style).
     *
     * @return the message itself when it would come out empty
     */
    static IChatComponent strip(IChatComponent message) {
        Symbols s = new Symbols();
        IChatComponent out = new ChatComponentText("");
        for (IChatComponent part : message) {
            String text = s.next(part.getUnformattedTextForChat());
            if (!text.isEmpty()) {
                ChatComponentText piece = new ChatComponentText(text);
                piece.setChatStyle(part.getChatStyle().createDeepCopy());
                out.appendSibling(piece);
            }
        }
        return s.any ? out : message;
    }

    /** The next part of the message: its text without symbols. */
    private String next(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            char ch = text.charAt(i);
            if (ch == CODE && i + 1 < text.length()) {
                out.append(ch).append(text.charAt(i + 1));
                i += 2;
                continue;
            }
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (kept(cp)) {
                if (gap && any && !(symbolGap && closing(cp))) {
                    out.append(' '); // "Bob ⚔: hi" -> "Bob: hi", not "Bob : hi"
                }
                out.appendCodePoint(cp);
                any = true;
                gap = false;
                symbolGap = false;
            } else {
                gap = true;
                symbolGap |= !Character.isWhitespace(cp);
            }
        }
        return out.toString();
    }
}
