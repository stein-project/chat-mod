/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The time of a message as text: 24 or 12 hours, with or without seconds. */
final class Stamps {

    private static final DateTimeFormatter H24 = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter H24_SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter H12 =
            DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter H12_SECONDS =
            DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH);
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    private Stamps() {}

    /** The time alone ("14:05", "2:05 PM"). */
    static String time(long millis, ChatConfig c) {
        DateTimeFormatter f =
                c.clock24
                        ? (c.stampSeconds ? H24_SECONDS : H24)
                        : (c.stampSeconds ? H12_SECONDS : H12);
        return f.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    /** What goes before a message: "[14:05] " in gray. */
    static String prefix(long millis, ChatConfig c) {
        return "§7[" + time(millis, c) + "] §r";
    }

    /** The date and time of a session divider. */
    static String date(long millis) {
        return DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
}
