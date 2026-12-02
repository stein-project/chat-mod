/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import net.minecraft.event.ClickEvent;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who wrote a chat message, and where the message itself starts after the author's part.
 *
 * <p>Servers format chat in many ways ({@code <nick> hi}, {@code [VIP] nick: hi}, {@code nick »
 * hi}, ranks glued to the nick), so this is a guess, tried in order of trust:
 *
 * <ol>
 *   <li>the game's own formats (a player's chat, an emote, a private message);
 *   <li>a part of the text, near the start, whose click writes a private message or opens a profile
 *       for a nick ({@code /msg nick}, {@code /tell nick}...), or whose shift-click inserts a nick:
 *       what servers put on the author's name;
 *   <li>a separator near the start ({@code :}, {@code »}, {@code >}...) after a word that is a
 *       player in the Tab list (any word that looks like a nick when the server hides the Tab).
 * </ol>
 *
 * Nothing found: a server message (a queue, a kill, a join). Private messages are recognized apart
 * ({@code From nick:}, {@code nick -> me}, the game's whisper) and always count as a player's.
 */
final class Author {

    /** How far into the message the author's part may end. */
    private static final int HEAD = 64;

    /** A private message: {@code [nick -> me]}, {@code From nick:}, {@code nick whispers}. */
    private static final Pattern PRIVATE =
            Pattern.compile(
                    "(?i)^\\W{0,3}(?:(?:from|to|de|para|desde|von|an)\\s+\\S+\\s*[:»>]"
                            + "|\\S+\\s*(?:->|→|➜)\\s*(?:me|you|mim|voc[eê]|t[uú]|m[ií])\\b"
                            + "|\\S+ whispers)");

    /**
     * A click that writes to a player or opens their profile: commands whose first word is always
     * the nick (party or friend commands are left out: "/party join" names no one).
     */
    private static final Pattern NICK_COMMAND =
            Pattern.compile(
                    "(?i)^/(?:msg|tell|w|whisper|m|pm|message|profile|perfil|viewprofile)"
                            + "\\s+([A-Za-z0-9_]{2,16})(?:\\s.*)?");

    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");

    /** The author's nick, or null for a server message. */
    String nick;

    /** Where the message itself starts in the plain text (0: the whole text). */
    int body;

    /** A private message (to or from the player). */
    boolean isPrivate;

    private Author() {}

    /** The author of a message; {@code plain} is its text without colors. */
    static Author of(IChatComponent message, String plain, Set<String> online) {
        Author a = new Author();
        a.isPrivate = PRIVATE.matcher(plain).find();
        if (a.game(message, plain) || a.clicked(message, plain) || a.separated(plain, online)) {
            return a;
        }
        if (a.isPrivate) {
            a.nick = ""; // a player wrote it, even if the name was not found
        }
        return a;
    }

    /** Is it a player's message (a nick was found, or it is private)? */
    boolean player() {
        return nick != null;
    }

    /** The message without the author's part. */
    String body(String plain) {
        return body <= 0 || body > plain.length() ? plain : plain.substring(body);
    }

    // ---- 1. the game's formats ----

    private boolean game(IChatComponent message, String plain) {
        if (message instanceof ChatComponentTranslation t) {
            String key = t.getKey();
            boolean whisper =
                    "commands.message.display.incoming".equals(key)
                            || "commands.message.display.outgoing".equals(key);
            boolean chat =
                    "chat.type.text".equals(key)
                            || "chat.type.emote".equals(key)
                            || "chat.type.announcement".equals(key);
            if (whisper || chat) {
                Object[] args = t.getFormatArgs();
                if (args.length >= 2) {
                    nick =
                            strip(
                                    args[0] instanceof IChatComponent c
                                            ? c.getUnformattedText()
                                            : "" + args[0]);
                    String text =
                            args[1] instanceof IChatComponent c
                                    ? strip(c.getUnformattedText())
                                    : strip("" + args[1]);
                    int at = plain.lastIndexOf(text);
                    body = at < 0 ? 0 : at;
                    isPrivate |= whisper;
                    return true;
                }
            }
        }
        if (plain.startsWith("<")) {
            int end = plain.indexOf('>');
            if (end > 1 && end < HEAD) {
                String inside = plain.substring(1, end);
                String n = lastNick(inside);
                if (n != null) {
                    nick = n;
                    body = Math.min(plain.length(), end + 1);
                    return true;
                }
            }
        }
        return false;
    }

    // ---- 2. a part with the author's click ----

    private boolean clicked(IChatComponent message, String plain) {
        int at = 0;
        for (IChatComponent part : message) {
            String text = strip(part.getUnformattedTextForChat());
            int end = at + text.length();
            if (at >= HEAD) {
                return false;
            }
            String n = nickOf(part);
            if (n != null && !text.isBlank()) {
                nick = n;
                body = afterSeparator(plain, Math.min(end, plain.length()));
                return true;
            }
            at = end;
        }
        return false;
    }

    private static String nickOf(IChatComponent part) {
        ClickEvent click = part.getChatStyle().getChatClickEvent();
        if (click != null && click.getValue() != null) {
            ClickEvent.Action action = click.getAction();
            if (action == ClickEvent.Action.SUGGEST_COMMAND
                    || action == ClickEvent.Action.RUN_COMMAND) {
                Matcher m = NICK_COMMAND.matcher(click.getValue().trim());
                if (m.matches()) {
                    return m.group(1);
                }
            }
        }
        String insertion = part.getChatStyle().getInsertion();
        if (insertion != null && NICK.matcher(insertion).matches()) {
            return insertion;
        }
        return null;
    }

    /** Past the separator that follows the author's part, if one is right there. */
    private static int afterSeparator(String plain, int from) {
        for (int i = from; i < plain.length() && i < from + 12; i++) {
            if (separator(plain.charAt(i))) {
                return i + 1;
            }
            if (Character.isLetterOrDigit(plain.charAt(i)) && i > from + 1) {
                break; // the message began
            }
        }
        return from;
    }

    // ---- 3. a nick before a separator ----

    private boolean separated(String plain, Set<String> online) {
        int limit = Math.min(plain.length(), HEAD);
        for (int i = 1; i < limit; i++) {
            if (!separator(plain.charAt(i))
                    || i + 1 < plain.length() && plain.charAt(i + 1) != ' ') {
                continue; // "12:30" or "a>b" are not separators
            }
            String n = lastNick(plain.substring(0, i));
            if (n != null && (online.size() <= 1 || online.contains(n.toLowerCase(Locale.ROOT)))) {
                nick = n;
                body = i + 1;
                return true;
            }
        }
        return false;
    }

    private static boolean separator(char ch) {
        return ch == ':' || ch == '»' || ch == '>' || ch == '›' || ch == '➤' || ch == '➡';
    }

    /** The last word in the text that could be a nick, or null. */
    static String lastNick(String text) {
        Matcher m = NICK.matcher(text);
        String last = null;
        while (m.find()) {
            boolean whole =
                    (m.start() == 0 || !word(text.charAt(m.start() - 1)))
                            && (m.end() == text.length() || !word(text.charAt(m.end())));
            if (whole) {
                last = m.group();
            }
        }
        return last;
    }

    private static boolean word(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_';
    }

    private static String strip(String s) {
        String out = EnumChatFormatting.getTextWithoutFormattingCodes(s);
        return out == null ? "" : out;
    }
}
