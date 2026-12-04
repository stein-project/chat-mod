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
 * hi}, {@code Party > [VIP] nick: hi}, ranks glued to the nick, tags after it), so this is a guess,
 * tried in order of trust:
 *
 * <ol>
 *   <li>the game's own formats (a player's chat, an emote, a private message);
 *   <li>private messages written by plugins ({@link Whispers});
 *   <li>a part of the text, near the start, whose click writes a private message or opens a profile
 *       for a nick ({@code /msg nick}, {@code /tell nick}...), or whose shift-click inserts a nick,
 *       followed by a separator ({@code :}, {@code »}, {@code >}...): what servers put on the
 *       author's name. A clickable name with no separator after it (a kill, a join) is not an
 *       author;
 *   <li>a separator near the start after a word that is a player in the Tab list;
 *   <li>the word right before a {@code :} (or {@code »}) when no word is in the Tab list, past
 *       ranks, tags and channels ({@code Guild > [VIP] nick [OFFICER]:}): players of a party or a
 *       guild in another lobby are not in the Tab list. Such an author is not {@link #verified}.
 * </ol>
 *
 * Nothing found: a server message (a queue, a kill, a join). The game's other translated lines
 * (joins, deaths, achievements) are always the server's.
 */
final class Author {

    /** How far into the message the author's part may end. */
    static final int HEAD = 64;

    private static final Pattern NICK_COMMAND =
            Pattern.compile(
                    "(?i)^/(?:msg|tell|w|whisper|m|pm|message|profile|perfil|viewprofile)"
                            + "\\s+([A-Za-z0-9_]{2,16})(?:\\s.*)?");

    static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");

    /** A translation key of the game's language files ("death.attack.player"). */
    private static final Pattern GAME_KEY = Pattern.compile("[a-z]+(?:\\.[A-Za-z0-9_]+)+");

    /**
     * Words that come before a separator in server lines and are never an author when the Tab list
     * does not say so (channels, notices), in lower case.
     */
    private static final Set<String> NOT_AUTHORS =
            Set.of(
                    "party",
                    "guild",
                    "officer",
                    "staff",
                    "team",
                    "global",
                    "local",
                    "lobby",
                    "clan",
                    "ally",
                    "allies",
                    "faction",
                    "chat",
                    "server",
                    "info",
                    "tip",
                    "tips",
                    "warning",
                    "error",
                    "queue",
                    "notice",
                    "alert",
                    "broadcast",
                    "announcement",
                    "news",
                    "reward",
                    "rewards",
                    "you",
                    "your",
                    "the",
                    "servidor",
                    "aviso",
                    "dica",
                    "erro",
                    "fila",
                    "anuncio",
                    "equipe",
                    "time",
                    "grupo",
                    "guilda",
                    "equipo",
                    "consejo",
                    "noticia",
                    "alerta",
                    "atencao");

    /** The author's nick, or null for a server message ("" for a private message, nick unknown). */
    String nick;

    /** Where the message itself starts in the plain text (0: the whole text). */
    int body;

    /** A private message (to or from the player). */
    boolean isPrivate;

    /** The player wrote it (an outgoing private message, or the author is the player). */
    boolean mine;

    /** The nick came from the game, a click on it or the Tab list (not only from the format). */
    boolean verified;

    private Author() {}

    /**
     * The author of a message.
     *
     * @param plain its text without colors
     * @param online the nicks in the Tab list, in lower case
     * @param self the player's nick
     */
    static Author of(IChatComponent message, String plain, Set<String> online, String self) {
        Author a = new Author();
        boolean other = a.game(message, plain, self);
        if (a.nick == null && !other) {
            if (!Whispers.find(a, plain, self)
                    && !a.clicked(message, plain)
                    && !a.separated(plain, online)) {
                a.guessed(plain, online);
            }
        } else if (a.nick == null) {
            Whispers.find(a, plain, self); // a plugin's whisper sent as a translation
        }
        if (a.nick != null && !self.isEmpty() && a.nick.equalsIgnoreCase(self)) {
            a.mine = true;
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

    /**
     * The game's formats; true for one of the game's other translated lines (a join, a death),
     * which are the server's and never searched for an author's click.
     */
    private boolean game(IChatComponent message, String plain, String self) {
        if (message instanceof ChatComponentTranslation t) {
            String key = t.getKey();
            boolean incoming = "commands.message.display.incoming".equals(key);
            boolean outgoing = "commands.message.display.outgoing".equals(key);
            boolean chat =
                    "chat.type.text".equals(key)
                            || "chat.type.emote".equals(key)
                            || "chat.type.announcement".equals(key);
            Object[] args = t.getFormatArgs();
            if ((incoming || outgoing || chat) && args.length >= 2) {
                // the outgoing whisper's first argument is whom it went to: the author is you
                nick = outgoing ? self : text(args[0]);
                mine = outgoing;
                verified = true;
                isPrivate = incoming || outgoing;
                String said = text(args[1]);
                int at = said.isEmpty() ? -1 : plain.lastIndexOf(said);
                body = at < 0 ? 0 : at;
                return false;
            }
            // a key of the game's language files (not a server's "%s: %s" pattern)
            return GAME_KEY.matcher(key).matches();
        }
        if (plain.startsWith("<")) {
            int end = plain.indexOf('>');
            if (end > 1 && end < HEAD) {
                String n = lastNick(plain.substring(1, end));
                if (n != null) {
                    nick = n;
                    verified = true;
                    body = Math.min(plain.length(), end + 1);
                }
            }
        }
        return false;
    }

    private static String text(Object arg) {
        return strip(arg instanceof IChatComponent c ? c.getUnformattedText() : "" + arg);
    }

    // ---- 3. a part with the author's click ----

    private boolean clicked(IChatComponent message, String plain) {
        int at = 0;
        for (IChatComponent part : message) {
            String text = strip(part.getUnformattedTextForChat());
            int start = at;
            at += text.length();
            if (start >= HEAD || start >= plain.length()) {
                return false;
            }
            String n = nickOf(part);
            if (n == null || text.isBlank()) {
                continue;
            }
            int end = Math.min(at, plain.length());
            // the whole line may carry the click: the message starts after the first separator
            int from = plain.indexOf(n, start);
            int inside = firstSeparator(plain, from < 0 || from >= end ? start : from, end);
            int after = inside >= 0 ? inside + 1 : afterSeparator(plain, end);
            if (after >= 0) {
                nick = n;
                verified = true;
                body = after;
                return true;
            }
            // a name with no separator after it: a kill, a join, a death; not an author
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

    /** The first separator in [from, to), or -1. */
    private static int firstSeparator(String plain, int from, int to) {
        for (int i = Math.max(1, from); i < to && i < HEAD; i++) {
            if (separatorAt(plain, i)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Past the separator right after the author's part (tags in brackets may sit between), or -1.
     */
    private static int afterSeparator(String plain, int from) {
        int letters = 0;
        for (int i = from; i < plain.length() && i < from + 24; i++) {
            char ch = plain.charAt(i);
            if (separator(ch)) {
                return i + 1;
            }
            if (ch == '[' || ch == '(') {
                int close = plain.indexOf(ch == '[' ? ']' : ')', i);
                if (close < 0 || close - i > 20) {
                    return -1;
                }
                i = close; // a tag after the name
            } else if (Character.isLetterOrDigit(ch) && ++letters > 1) {
                return -1; // the message began
            }
        }
        return -1;
    }

    // ---- 4. a player of the Tab list before a separator ----

    private boolean separated(String plain, Set<String> online) {
        if (online.size() <= 1) {
            return false; // the server hides the Tab list (only you are in it)
        }
        int limit = Math.min(plain.length(), HEAD);
        for (int i = 1; i < limit; i++) {
            if (!separatorAt(plain, i)) {
                continue;
            }
            String n = onlineNick(plain, i, online);
            if (n != null) {
                nick = n;
                verified = true;
                body = i + 1;
                return true;
            }
        }
        return false;
    }

    /** The last whole word before {@code end} that is in the Tab list, or null. */
    private static String onlineNick(String plain, int end, Set<String> online) {
        Matcher m = NICK.matcher(plain).region(0, end);
        String found = null;
        while (m.find()) {
            if (whole(plain, m.start(), m.end())
                    && online.contains(m.group().toLowerCase(Locale.ROOT))) {
                found = m.group();
            }
        }
        return found;
    }

    // ---- 5. the word before a ":" ----

    private void guessed(String plain, Set<String> online) {
        int limit = Math.min(plain.length(), HEAD);
        int at = -1;
        for (int i = 1; i < limit && at < 0; i++) {
            if (plain.charAt(i) == ':' && separatorAt(plain, i)) {
                at = i;
            }
        }
        for (int i = 1; i < limit && at < 0; i++) {
            char ch = plain.charAt(i);
            if ((ch == '»' || ch == '›' || ch == '➤') && separatorAt(plain, i)) {
                at = i; // "nick » hi" with no ":" in the head
            }
        }
        if (at < 0) {
            return;
        }
        String n = nickBefore(plain, at);
        if (n != null
                && !NOT_AUTHORS.contains(n.toLowerCase(Locale.ROOT))
                && !afterWord(plain, plain.lastIndexOf(n, at))) {
            nick = n;
            verified = online.contains(n.toLowerCase(Locale.ROOT));
            body = at + 1;
        }
    }

    /**
     * Is the word at {@code start} part of a sentence ("To do:", "De volta:")? True when an
     * ordinary word (one with a small letter) comes right before it; ranks ({@code VIP Bob:}),
     * tags, symbols and channels ({@code Party > Bob:}) do not count.
     */
    private static boolean afterWord(String plain, int start) {
        int i = start - 1;
        while (i >= 0 && plain.charAt(i) == ' ') {
            i--;
        }
        boolean small = false;
        for (; i >= 0 && word(plain.charAt(i)); i--) {
            small |= Character.isLowerCase(plain.charAt(i));
        }
        return small;
    }

    /**
     * The word right before {@code end}, past tags in brackets and symbols ({@code Bob [GUILD]},
     * {@code ⚔ Bob ⚔}); null when it is not a nick or is a tag itself.
     */
    static String nickBefore(String plain, int end) {
        int i = end - 1;
        while (i >= 0) {
            char ch = plain.charAt(i);
            if (ch == ']' || ch == ')') {
                int open = plain.lastIndexOf(ch == ']' ? '[' : '(', i);
                if (open < 0 || i - open > 24) {
                    return null;
                }
                i = open - 1; // a tag after the name
            } else if (!word(ch)) {
                i--;
            } else {
                break;
            }
        }
        int wordEnd = i + 1;
        while (i >= 0 && word(plain.charAt(i))) {
            i--;
        }
        int start = i + 1;
        if (start >= wordEnd || start > 0 && plain.charAt(start - 1) == '[') {
            return null;
        }
        String w = plain.substring(start, wordEnd);
        return NICK.matcher(w).matches() ? w : null;
    }

    // ---- shared ----

    /** A separator at {@code i}: followed by a space or the end ("12:30" and "a>b" are not). */
    private static boolean separatorAt(String plain, int i) {
        return separator(plain.charAt(i))
                && (i + 1 == plain.length() || plain.charAt(i + 1) == ' ');
    }

    private static boolean separator(char ch) {
        return ch == ':' || ch == '»' || ch == '>' || ch == '›' || ch == '➤' || ch == '➡';
    }

    /** The last word in the text that could be a nick, or null. */
    static String lastNick(String text) {
        Matcher m = NICK.matcher(text);
        String last = null;
        while (m.find()) {
            if (whole(text, m.start(), m.end())) {
                last = m.group();
            }
        }
        return last;
    }

    private static boolean whole(String text, int start, int end) {
        return (start == 0 || !word(text.charAt(start - 1)))
                && (end == text.length() || !word(text.charAt(end)));
    }

    static boolean word(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_';
    }

    static String strip(String s) {
        String out = EnumChatFormatting.getTextWithoutFormattingCodes(s);
        return out == null ? "" : out;
    }
}
