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
 * A message as Chat put it in the chat: an empty text whose parts are the time, the message (or the
 * message without symbols) and the repeat count, plus what Chat knows about it. The chat keeps this
 * object itself, so the menu, the copy and the filter read it back from the message under the
 * mouse. A copy of it (another mod's) is a plain text again and loses this.
 */
final class Line extends ChatComponentText {

    /** The message as it came, for copying (no time, no count, symbols kept). */
    final IChatComponent original;

    /** The repeat count's part, kept on the same row as the last word; null without one. */
    IChatComponent count;

    /** It is highlighted as a mention. */
    boolean mention;

    /** It came from the server and no player wrote it (the filter may hide it). */
    boolean fromServer;

    /**
     * It came from the server and who wrote it was not worked out yet (with mentions, hiding and
     * the history off, that waits until the filter asks).
     */
    boolean unsorted;

    /** Its shape for "not a mention" ({@link Mentions#shape}), worked out when it arrived. */
    String shape;

    Line(IChatComponent original) {
        super("");
        this.original = original;
    }
}
