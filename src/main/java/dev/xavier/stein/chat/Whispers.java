/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Private messages written by plugins, both ways: {@code From [VIP] nick: hi}, {@code [nick -> me]
 * hi}, {@code nick whispers to you: hi} come from someone; {@code To nick: hi}, {@code [me -> nick]
 * hi}, {@code You whisper to nick: hi} are the player's own. Ranks and symbols may sit before the
 * nick and a tag after it.
 */
final class Whispers {

    /** Up to three ranks or symbols before a nick: {@code [VIP] }, {@code (Staff) }, {@code ✦ }. */
    private static final String RANKS =
            "(?:\\[[^\\]]{1,24}\\]\\s*|\\([^)]{1,24}\\)\\s*|[^\\s\\w\\[(]\\S{0,8}\\s+){0,3}";

    private static final String NICK = "([A-Za-z0-9_]{2,16})";

    /** An optional tag after the nick, then the separator. */
    private static final String TAIL = "(?:\\s*\\[[^\\]]{1,24}\\])?\\s*[:»>➤]";

    private static final Pattern FROM =
            Pattern.compile("(?i)^\\W{0,3}(?:from|desde|von)\\s+" + RANKS + NICK + TAIL);

    private static final Pattern TO =
            Pattern.compile("(?i)^\\W{0,3}(?:to|para)\\s+" + RANKS + NICK + TAIL);

    private static final Pattern ARROW =
            Pattern.compile(
                    "^\\W{0,3}"
                            + RANKS
                            + "([^\\s\\[\\]()]{2,16})\\s*(?:->|→|➜|➡)\\s*"
                            + RANKS
                            + "([^\\s\\[\\]():]{2,16})(?=\\s*[\\]):»>]|\\s|$)");

    private static final Pattern WHISPERS =
            Pattern.compile("(?i)^\\W{0,3}" + RANKS + NICK + "\\s+whispers(?:\\s+to\\s+you)?");

    private static final Pattern WHISPER_TO =
            Pattern.compile("(?i)^\\W{0,3}you\\s+whisper\\s+to\\s+" + RANKS + NICK);

    /** "Me" in the arrow forms, in lower case. */
    private static final Set<String> ME =
            Set.of("me", "you", "mim", "voce", "você", "tu", "tú", "mi", "mí", "eu", "yo", "ich");

    /** Words after "from" or "to" that are not a nick ("To do:", "Para todos:"), in lower case. */
    private static final Set<String> NOT_NICKS =
            Set.of(
                    "do",
                    "all",
                    "now",
                    "everyone",
                    "everybody",
                    "here",
                    "there",
                    "the",
                    "you",
                    "me",
                    "todos",
                    "todas",
                    "volta",
                    "ti",
                    "er",
                    "sie",
                    "all_players");

    private Whispers() {}

    /** Fills {@code a} when the line is a plugin's private message; false when it is not one. */
    static boolean find(Author a, String plain, String self) {
        Matcher m = FROM.matcher(plain);
        if (m.find() && nick(m.group(1))) {
            return from(a, m.group(1), plain, m.end());
        }
        m = TO.matcher(plain);
        if (m.find() && nick(m.group(1))) {
            return mine(a, self, plain, m.end());
        }
        m = WHISPER_TO.matcher(plain);
        if (m.find()) {
            return mine(a, self, plain, m.end());
        }
        m = ARROW.matcher(plain);
        if (m.find()) {
            String left = m.group(1);
            String right = m.group(2);
            if (me(left, self)) {
                return mine(a, self, plain, m.end());
            }
            if (me(right, self) && Author.NICK.matcher(left).matches()) {
                return from(a, left, plain, m.end());
            }
        }
        m = WHISPERS.matcher(plain);
        if (m.find()) {
            return from(a, m.group(1), plain, m.end());
        }
        return false;
    }

    private static boolean nick(String word) {
        return !NOT_NICKS.contains(word.toLowerCase(Locale.ROOT));
    }

    private static boolean me(String word, String self) {
        return ME.contains(word.toLowerCase(Locale.ROOT))
                || !self.isEmpty() && word.equalsIgnoreCase(self);
    }

    private static boolean from(Author a, String nick, String plain, int end) {
        a.nick = nick;
        a.isPrivate = true;
        a.body = skip(plain, end);
        return true;
    }

    private static boolean mine(Author a, String self, String plain, int end) {
        a.nick = self;
        a.mine = true;
        a.isPrivate = true;
        a.body = skip(plain, end);
        return true;
    }

    /** Past the brackets, separator and spaces that close the sender's part. */
    private static int skip(String plain, int at) {
        while (at < plain.length() && " ]):»>➤".indexOf(plain.charAt(at)) >= 0) {
            at++;
        }
        return at;
    }
}
