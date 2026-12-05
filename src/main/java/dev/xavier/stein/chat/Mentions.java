/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Finds mentions in a message: the player's own name and the words they added, as whole words and
 * ignoring case, or as their own regular expressions. The patterns are compiled again only when the
 * words, the name or the mode change.
 *
 * <p>Only the message itself counts, never its author's part ({@link Author}): a player called like
 * you talking does not mention you. By default only what a player wrote counts (an option adds the
 * server's messages). Your own messages never count: the author is you, or the line ends with what
 * you sent in the last {@link #ECHO_MILLIS} as whole words (compared without colors, symbols, case
 * or repeated spaces, since servers decorate the echo). Lines the player marked as "not a mention"
 * are kept per server by their shape ({@link #shape}, worked out when the line arrived) and lines
 * of a {@link #similar} shape are ignored from then on.
 */
final class Mentions {

    /** A line this soon after one you sent, ending with it, is your own echo. */
    private static final long ECHO_MILLIS = 10_000;

    /** A sent text shorter than this is never compared ("ok", "gg" end too many lines). */
    private static final int ECHO_MIN = 3;

    /** Shapes kept per server; past this the oldest goes. */
    private static final int SHAPES_PER_SERVER = 100;

    /** Servers (and worlds) with shapes kept; past this the one learned from longest ago goes. */
    static final int SERVERS = 50;

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_]+");

    /** A word of a shape, or its {@code *} and {@code #}. */
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}_]+|[*#]");

    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** Commands whose text starts after the nick ("/msg Bob hi"), in lower case. */
    private static final Set<String> TO_NICK =
            Set.of("msg", "tell", "w", "whisper", "m", "pm", "message", "t");

    /** Commands followed by the text itself ("/r hi", "/pc hi"), in lower case. */
    private static final Set<String> TEXT =
            Set.of(
                    "r", "reply", "pc", "gc", "ac", "oc", "cc", "sc", "pchat", "gchat", "achat",
                    "shout", "me", "say", "g", "l");

    private final List<Pattern> patterns = new ArrayList<>();
    private String compiledName;
    private int compiledVersion = -1;
    private int version;

    private String namedFor;
    private Pattern named;

    private String lastSent = "";
    private String lastSentWord = "";
    private long lastSentAt;

    /** The words that failed to compile as regular expressions, for the Panel. */
    final List<String> invalid = new ArrayList<>();

    /** The options changed: the patterns are made again before the next message. */
    void changed() {
        version++;
    }

    /** The player sent this (chat or command); a command's text counts without the command. */
    void sent(String message) {
        String m = message == null ? "" : message.trim();
        if (m.startsWith("/")) {
            String[] words = m.substring(1).split(" ", 3);
            String command = words[0].toLowerCase(Locale.ROOT);
            if (TO_NICK.contains(command)) {
                m = words.length > 2 ? words[2] : "";
            } else if (TEXT.contains(command)) {
                m = words.length > 1 ? m.substring(m.indexOf(' ') + 1) : "";
            } else {
                m = "";
            }
        }
        lastSent = loose(m);
        lastSentWord = " " + lastSent;
        lastSentAt = System.currentTimeMillis();
    }

    /**
     * Does this message mention the player (learned "not a mention" shapes aside: {@link
     * #learned})?
     *
     * @param plain the message's text, no color codes
     * @param author who wrote it
     * @param name the player's nick
     * @param online the nicks in the Tab list, in lower case
     */
    boolean matches(String plain, Author author, String name, Set<String> online, ChatConfig c) {
        compile(name, c);
        if (patterns.isEmpty()) {
            return false;
        }
        if (!author.player() && !c.mentionServer) {
            return false;
        }
        if (author.mine) {
            return false; // your own message, or a private message you sent
        }
        boolean otherPlayer =
                author.verified
                        && author.nick != null
                        && online.contains(author.nick.toLowerCase(Locale.ROOT));
        if (!otherPlayer && isEcho(plain)) {
            return false; // the author is unknown or a display name: maybe your message, decorated
        }
        String body = author.body(plain);
        for (Pattern p : patterns) {
            if (p.matcher(body).find()) {
                return true;
            }
        }
        return false;
    }

    /** Did the player mark lines of this shape as "not a mention" on this server? */
    static boolean learned(ChatConfig c, String place, String shape) {
        List<String> shapes = c.notMentions.get(place);
        if (shapes != null) {
            for (String s : shapes) {
                if (similar(s, shape)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Two shapes alike: the same words and the same text between them, a {@code *} on either side
     * standing for any word (a nick in the Tab list on one day may be gone the next).
     */
    static boolean similar(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        Matcher ma = TOKEN.matcher(a);
        Matcher mb = TOKEN.matcher(b);
        int ea = 0;
        int eb = 0;
        while (true) {
            boolean fa = ma.find();
            boolean fb = mb.find();
            if (fa != fb) {
                return false;
            }
            int sa = fa ? ma.start() : a.length();
            int sb = fb ? mb.start() : b.length();
            if (sa - ea != sb - eb || !a.regionMatches(ea, b, eb, sa - ea)) {
                return false; // the text between the words differs
            }
            if (!fa) {
                return true;
            }
            String ta = ma.group();
            String tb = mb.group();
            boolean any = ta.equals("*") && !tb.equals("#") || tb.equals("*") && !ta.equals("#");
            if (!any && !ta.equals(tb)) {
                return false;
            }
            ea = ma.end();
            eb = mb.end();
        }
    }

    /** Is the player's own name in the message itself (whatever the options)? */
    boolean names(String plain, Author author, String name) {
        if (name.isEmpty()) {
            return false;
        }
        if (!name.equals(namedFor)) {
            namedFor = name;
            named = word(name);
        }
        return named.matcher(author.body(plain)).find();
    }

    /** The line is the player's own message coming back: the same words, as a whole, at the end. */
    private boolean isEcho(String plain) {
        if (lastSent.length() < ECHO_MIN || System.currentTimeMillis() - lastSentAt > ECHO_MILLIS) {
            return false;
        }
        String l = loose(plain);
        return l.equals(lastSent) || l.endsWith(lastSentWord);
    }

    /**
     * The player says lines of this shape are not mentions here. The servers learned from longest
     * ago go past {@link #SERVERS}.
     */
    static void learn(ChatConfig c, String place, String shape) {
        List<String> shapes = c.notMentions.remove(place);
        if (shapes == null) {
            shapes = new ArrayList<>();
        }
        c.notMentions.put(place, shapes); // the most recent last
        if (!shapes.contains(shape)) {
            shapes.add(shape);
            while (shapes.size() > SHAPES_PER_SERVER) {
                shapes.remove(0);
            }
        }
        Iterator<String> oldest = c.notMentions.keySet().iterator();
        while (c.notMentions.size() > SERVERS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    /**
     * A line's shape, worked out when it arrives (with that moment's Tab list): lower case, the
     * player's, the author's and the Tab list's nicks as {@code *}, and so are words that only a
     * nick looks like (a digit, an underscore or a capital inside: "Mine100", "Cool_Nick",
     * "CoolNick"), every number as {@code #}, spaces collapsed. "Bob killed Breno (3)" and "Ann
     * killed Breno (12)" have the same shape.
     */
    static String shape(String plain, String name, String author, Set<String> online) {
        String self = name.toLowerCase(Locale.ROOT);
        String by = author == null ? "" : author.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(plain.length());
        Matcher m = WORD.matcher(plain);
        int at = 0;
        while (m.find()) {
            out.append(plain, at, m.start());
            String w = m.group();
            String lower = w.toLowerCase(Locale.ROOT);
            if (w.chars().allMatch(Character::isDigit)) {
                out.append('#');
            } else if (lower.equals(self)
                    || lower.equals(by)
                    || online.contains(lower)
                    || nickLike(w)) {
                out.append('*');
            } else {
                out.append(lower);
            }
            at = m.end();
        }
        out.append(plain, at, plain.length());
        return SPACES.matcher(out.toString().toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    /** A word only a nick looks like: a digit, an underscore or a capital after a small letter. */
    private static boolean nickLike(String w) {
        if (!Author.NICK.matcher(w).matches()) {
            return false;
        }
        boolean lower = false;
        for (int i = 0; i < w.length(); i++) {
            char ch = w.charAt(i);
            if (ch == '_' || Character.isDigit(ch) || lower && Character.isUpperCase(ch)) {
                return true;
            }
            lower |= Character.isLowerCase(ch);
        }
        return false;
    }

    /** Letters and numbers only, single spaces, lower case: an echo decorated by the server. */
    static String loose(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean gap = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '§' && i < text.length()) {
                i++; // a color code
            } else if (Character.isLetterOrDigit(cp)) {
                if (gap && out.length() > 0) {
                    out.append(' ');
                }
                out.appendCodePoint(Character.toLowerCase(cp));
                gap = false;
            } else {
                gap = true;
            }
        }
        return out.toString();
    }

    private void compile(String name, ChatConfig c) {
        if (version == compiledVersion && name.equals(compiledName)) {
            return;
        }
        compiledVersion = version;
        compiledName = name;
        patterns.clear();
        invalid.clear();
        if (c.mentionName && !name.isEmpty()) {
            patterns.add(word(name));
        }
        for (String w : c.mentionWords) {
            if (w == null || w.trim().isEmpty()) {
                continue;
            }
            if (!c.mentionRegex) {
                patterns.add(word(w.trim()));
                continue;
            }
            try {
                patterns.add(Pattern.compile(w, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
            } catch (PatternSyntaxException e) {
                invalid.add(w);
            }
        }
    }

    /** A word on its own (not inside another), any case. */
    private static Pattern word(String w) {
        return Pattern.compile(
                "(?<![\\p{L}\\p{N}_])"
                        + Pattern.quote(w.toLowerCase(Locale.ROOT))
                        + "(?![\\p{L}\\p{N}_])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
