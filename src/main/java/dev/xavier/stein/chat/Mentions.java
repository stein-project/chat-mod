/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import java.util.ArrayList;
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
 * you sent in the last {@link #ECHO_MILLIS} (compared without colors, symbols, case or repeated
 * spaces, since servers decorate the echo). Lines the player marked as "not a mention" are kept per
 * server by their shape ({@link #shape}) and ignored from then on.
 */
final class Mentions {

    /** A line this soon after one you sent, ending with it, is your own echo. */
    private static final long ECHO_MILLIS = 10_000;

    /** Shapes kept per server; past this the oldest goes. */
    private static final int SHAPES_PER_SERVER = 100;

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_]+");

    private final List<Pattern> patterns = new ArrayList<>();
    private String compiledFor;

    private String namedFor;
    private Pattern named;

    private String lastSent = "";
    private long lastSentAt;

    /** The words that failed to compile as regular expressions, for the Panel. */
    final List<String> invalid = new ArrayList<>();

    /** The player sent this (chat or command). */
    void sent(String message) {
        String m = message == null ? "" : message.trim();
        lastSent = m.startsWith("/") ? "" : loose(m);
        lastSentAt = System.currentTimeMillis();
    }

    /**
     * Does this message mention the player?
     *
     * @param plain the message's text, no color codes
     * @param author who wrote it
     * @param name the player's nick
     * @param online the nicks in the Tab list, in lower case
     * @param place this server's key in {@link ChatConfig#notMentions}
     */
    boolean matches(
            String plain,
            Author author,
            String name,
            Set<String> online,
            ChatConfig c,
            String place) {
        compile(name, c);
        if (patterns.isEmpty()) {
            return false;
        }
        if (!author.player() && !c.mentionServer) {
            return false;
        }
        if (author.nick != null && !name.isEmpty() && author.nick.equalsIgnoreCase(name)) {
            return false; // your own message
        }
        boolean otherPlayer =
                author.nick != null && online.contains(author.nick.toLowerCase(Locale.ROOT));
        if (!otherPlayer && isEcho(plain)) {
            return false; // the author is unknown or a display name: maybe your message, decorated
        }
        String body = author.body(plain);
        boolean found = false;
        for (Pattern p : patterns) {
            if (p.matcher(body).find()) {
                found = true;
                break;
            }
        }
        if (!found) {
            return false;
        }
        List<String> shapes = c.notMentions.get(place);
        return shapes == null
                || shapes.isEmpty()
                || !shapes.contains(shape(plain, name, author.nick, online));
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

    private boolean isEcho(String plain) {
        if (lastSent.isEmpty() || System.currentTimeMillis() - lastSentAt > ECHO_MILLIS) {
            return false;
        }
        return loose(plain).endsWith(lastSent);
    }

    /** The player says this line is not a mention: lines of the same shape are ignored here. */
    static void learn(
            ChatConfig c,
            String place,
            String plain,
            String name,
            String author,
            Set<String> online) {
        List<String> shapes = c.notMentions.computeIfAbsent(place, k -> new ArrayList<>());
        String shape = shape(plain, name, author, online);
        if (!shapes.contains(shape)) {
            shapes.add(shape);
            while (shapes.size() > SHAPES_PER_SERVER) {
                shapes.remove(0);
            }
        }
    }

    /**
     * A line's shape: lower case, the player's, the author's and the Tab list's nicks as {@code *},
     * every number as {@code #}, spaces collapsed. "Bob killed Breno (3)" and "Ann killed Breno
     * (12)" have the same shape.
     */
    static String shape(String plain, String name, String author, Set<String> online) {
        String lower = plain.toLowerCase(Locale.ROOT);
        String self = name.toLowerCase(Locale.ROOT);
        String by = author == null ? "" : author.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        Matcher m = WORD.matcher(lower);
        int at = 0;
        while (m.find()) {
            out.append(lower, at, m.start());
            String w = m.group();
            if (w.equals(self) || w.equals(by) || online.contains(w)) {
                out.append('*');
            } else if (w.chars().allMatch(Character::isDigit)) {
                out.append('#');
            } else {
                out.append(w);
            }
            at = m.end();
        }
        out.append(lower, at, lower.length());
        return out.toString().replaceAll("\\s+", " ").trim();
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
        String key = name + '\u0000' + c.mentionName + c.mentionRegex + c.mentionWords;
        if (key.equals(compiledFor)) {
            return;
        }
        compiledFor = key;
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
