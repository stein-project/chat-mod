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

/**
 * Chat's settings, {@code config/steinchat.json}. The field names are the file's keys: they never
 * change (a new option is a new field). Everything starts as the game's chat: each feature is
 * turned on by the player.
 */
final class ChatConfig {

    /** The repeat count after a stacked message: {@code (x3)}. */
    static final int COUNT_PARENS = 0;

    /** {@code [x3]}. */
    static final int COUNT_BRACKETS = 1;

    /** {@code x3}. */
    static final int COUNT_PLAIN = 2;

    static final int COUNT_STYLES = 3;

    /** The time before every message. */
    static final int STAMP_ALWAYS = 0;

    /** The time only next to the message under the mouse, in the open chat. */
    static final int STAMP_HOVER = 1;

    static final int STAMP_MODES = 2;

    // ---- stacking ----

    /**
     * The same message again, within {@link #stackSeconds}, replaces the older one with a count.
     */
    boolean stack = false;

    /** How far back a repeat is stacked. */
    int stackSeconds = 60;

    /** Only a repeat right after the same message is stacked. */
    boolean stackConsecutive = false;

    /** One of the COUNT_ constants. */
    int stackStyle = COUNT_PARENS;

    // ---- history ----

    /** The chat of each server (and world) is saved, per account, and comes back on joining. */
    boolean history = false;

    /** A line with the date marks where each session starts. */
    boolean sessionDivider = true;

    /** Messages the chat keeps (the game keeps 100). */
    int historyLimit = 100;

    // ---- timestamps ----

    boolean timestamps = false;

    /** One of the STAMP_ constants. */
    int stampMode = STAMP_ALWAYS;

    /** 24-hour clock (otherwise 12-hour with AM/PM). */
    boolean clock24 = true;

    boolean stampSeconds = false;

    // ---- clicks and input ----

    /**
     * A click that runs a command asks first, showing the command. On by default: unlike the other
     * options it protects the player (a server text can run any command on a click).
     */
    boolean safeClicks = true;

    /** With the chat open, what a text under the mouse does when clicked is shown. */
    boolean clickHint = false;

    /** Shift+Enter sends and keeps the chat open. */
    boolean shiftEnter = false;

    // ---- per-message actions ----

    /** A copy button at the end of the message under the mouse. */
    boolean copyButton = false;

    /** A search field in the open chat (also Ctrl+F). */
    boolean search = false;

    // ---- mentions ----

    boolean mentions = false;

    /** Your own name counts as a mention. */
    boolean mentionName = true;

    /** More words (or patterns, with {@link #mentionRegex}) that count as a mention. */
    List<String> mentionWords = new ArrayList<>();

    /** The words are regular expressions. */
    boolean mentionRegex = false;

    boolean mentionSound = true;

    /** The game color code of the highlight behind a mention ("e" yellow). */
    String mentionColor = "e";

    /** Repairs what a hand-edited file may leave. */
    void normalize() {
        if (stackStyle < 0 || stackStyle >= COUNT_STYLES) {
            stackStyle = COUNT_PARENS;
        }
        if (stampMode < 0 || stampMode >= STAMP_MODES) {
            stampMode = STAMP_ALWAYS;
        }
        stackSeconds = Math.max(5, Math.min(600, stackSeconds));
        historyLimit = Math.max(100, Math.min(1000, historyLimit));
        if (mentionWords == null) {
            mentionWords = new ArrayList<>();
        }
        if (mentionColor == null || mentionColor.length() != 1) {
            mentionColor = "e";
        }
    }
}
