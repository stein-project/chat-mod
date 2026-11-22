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
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Finds mentions in a message: the player's own name and the words they added, as whole words and
 * ignoring case, or as their own regular expressions. The patterns are compiled again only when the
 * words, the name or the mode change. Your own messages (the echo of what you just sent, or the
 * game's {@code <name>} format) do not count.
 */
final class Mentions {

    /** A message this soon after one you sent, containing it, is your own echo. */
    private static final long ECHO_MILLIS = 3000;

    private final List<Pattern> patterns = new ArrayList<>();
    private String compiledFor;

    private String lastSent = "";
    private long lastSentAt;

    /** The words that failed to compile as regular expressions, for the Panel. */
    final List<String> invalid = new ArrayList<>();

    /** The player sent this (chat or command). */
    void sent(String message) {
        lastSent = message == null ? "" : message.trim();
        lastSentAt = System.currentTimeMillis();
    }

    /** Does this message (plain text, no color codes) mention the player? */
    boolean matches(String plain, String name, ChatConfig c) {
        compile(name, c);
        if (patterns.isEmpty() || isOwn(plain, name)) {
            return false;
        }
        for (Pattern p : patterns) {
            if (p.matcher(plain).find()) {
                return true;
            }
        }
        return false;
    }

    private boolean isOwn(String plain, String name) {
        if (!name.isEmpty() && plain.startsWith("<" + name + ">")) {
            return true;
        }
        return !lastSent.isEmpty()
                && !lastSent.startsWith("/")
                && System.currentTimeMillis() - lastSentAt < ECHO_MILLIS
                && plain.contains(lastSent);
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
