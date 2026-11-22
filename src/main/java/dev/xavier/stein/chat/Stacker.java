/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Chat;

import java.util.ArrayList;

/**
 * Stacks repeated messages: the same text again (colors included) within the window takes the older
 * copy out of the chat and comes in with a count, "message (x3)". Only the latest copy of each text
 * is remembered, and only the last {@link #KEEP} messages.
 */
final class Stacker {

    /** Messages remembered for stacking; a repeat further back than this comes in as new. */
    private static final int KEEP = 64;

    /** A message in the chat: its text before the count and the time, and its count. */
    private static final class Entry {
        final String key;
        final Object message;
        final long time;
        final int count;

        Entry(String key, Object message, long time, int count) {
            this.key = key;
            this.message = message;
            this.time = time;
            this.count = count;
        }
    }

    private final ArrayList<Entry> recent = new ArrayList<>();

    /** The message the last {@link #arrive} took out of the chat, or null. */
    Object removed;

    /**
     * A message arrives: if it repeats one within the window, the older copy leaves the chat.
     *
     * @param key the message's text with its color codes
     * @return the count the new message carries (1: not a repeat)
     */
    int arrive(String key, long now, ChatConfig c) {
        removed = null;
        if (key.trim().isEmpty()) {
            return 1;
        }
        long window = c.stackSeconds * 1000L;
        int from = recent.size() - 1;
        int to = c.stackConsecutive ? from : 0;
        for (int i = from; i >= to && i >= 0; i--) {
            Entry e = recent.get(i);
            if (now - e.time > window) {
                break; // older ones are older still
            }
            if (e.key.equals(key)) {
                recent.remove(i);
                if (Chat.removeMessage(e.message)) {
                    removed = e.message;
                    return e.count + 1;
                }
                return 1; // gone from the chat already (cleared, scrolled past the limit)
            }
        }
        return 1;
    }

    /** The message as it entered the chat, for the next repeat. */
    void remember(String key, Object message, long now, int count) {
        recent.add(new Entry(key, message, now, count));
        if (recent.size() > KEEP) {
            recent.remove(0);
        }
    }

    /** A new chat (another server): nothing to stack with. */
    void reset() {
        recent.clear();
        removed = null;
    }

    /** The count after a stacked message, in the chosen style. */
    static String countText(int count, int style) {
        return switch (style) {
            case ChatConfig.COUNT_BRACKETS -> " §7[x" + count + "]";
            case ChatConfig.COUNT_PLAIN -> " §7x" + count;
            default -> " §7(x" + count + ")";
        };
    }
}
