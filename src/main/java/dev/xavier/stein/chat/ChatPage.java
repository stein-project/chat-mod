/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Keys;
import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.Option;
import dev.xavier.stein.loader.api.Page;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Chat's page in the Panel, one section per feature. */
final class ChatPage {

    /** Sub-options are indented under their option. */
    private static final String INDENT = "  ";

    private ChatPage() {}

    private static Option toggle(
            SteinChat mod, String key, BooleanSupplier get, Consumer<Boolean> set) {
        return Option.toggle(
                Lang.tr(key),
                get,
                v -> {
                    set.accept(v);
                    mod.save();
                });
    }

    private static String[] names(String... keys) {
        String[] out = new String[keys.length];
        for (int i = 0; i < keys.length; i++) {
            out[i] = Lang.tr(keys[i]);
        }
        return out;
    }

    /** Builds the page; the Panel calls it every time it opens. */
    static void build(SteinChat mod, Page page) {
        ChatConfig c = mod.config();
        page.icon("list");

        page.section(Lang.tr("steinchat.section.stack"));
        page.option(toggle(mod, "steinchat.stack", () -> c.stack, v -> c.stack = v));
        page.option(
                Option.slider(
                                INDENT + Lang.tr("steinchat.stackSeconds"),
                                5,
                                600,
                                5,
                                () -> c.stackSeconds,
                                v -> {
                                    c.stackSeconds = (int) v;
                                    mod.save();
                                },
                                v -> Lang.tr("steinchat.seconds", (int) v))
                        .visibleWhen(() -> c.stack));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.stackConsecutive"),
                                () -> c.stackConsecutive,
                                v -> {
                                    c.stackConsecutive = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.stack));
        page.option(
                Option.cycle(
                                INDENT + Lang.tr("steinchat.stackStyle"),
                                new String[] {"(x3)", "[x3]", "x3"},
                                () -> c.stackStyle,
                                v -> {
                                    c.stackStyle = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.stack));

        page.section(Lang.tr("steinchat.section.history"));
        page.option(
                toggle(mod, "steinchat.history", () -> c.history, v -> c.history = v)
                        .describe(Lang.tr("steinchat.history.about")));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.sessionDivider"),
                                () -> c.sessionDivider,
                                v -> {
                                    c.sessionDivider = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.history));
        page.option(
                Option.slider(
                        Lang.tr("steinchat.historyLimit"),
                        100,
                        1000,
                        50,
                        () -> c.historyLimit,
                        v -> {
                            c.historyLimit = (int) v;
                            mod.save();
                        },
                        v -> Lang.tr("steinchat.messages", (int) v)));
        page.option(
                Option.action(
                        Lang.tr("steinchat.history.erase"),
                        Lang.tr("steinchat.history.eraseButton"),
                        () -> mod.history.eraseAll()));

        page.section(Lang.tr("steinchat.section.stamps"));
        page.option(toggle(mod, "steinchat.timestamps", () -> c.timestamps, v -> c.timestamps = v));
        page.option(
                Option.cycle(
                                INDENT + Lang.tr("steinchat.stampMode"),
                                names("steinchat.stampMode.always", "steinchat.stampMode.hover"),
                                () -> c.stampMode,
                                v -> {
                                    c.stampMode = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.timestamps));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.clock24"),
                                () -> c.clock24,
                                v -> {
                                    c.clock24 = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.timestamps));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.stampSeconds"),
                                () -> c.stampSeconds,
                                v -> {
                                    c.stampSeconds = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.timestamps));

        page.section(Lang.tr("steinchat.section.open"));
        page.option(toggle(mod, "steinchat.safeClicks", () -> c.safeClicks, v -> c.safeClicks = v));
        page.option(
                toggle(mod, "steinchat.clickHint", () -> c.clickHint, v -> c.clickHint = v)
                        .describe(Lang.tr("steinchat.clickHint.about")));
        page.option(toggle(mod, "steinchat.shiftEnter", () -> c.shiftEnter, v -> c.shiftEnter = v));
        page.option(toggle(mod, "steinchat.copyButton", () -> c.copyButton, v -> c.copyButton = v));
        page.option(toggle(mod, "steinchat.search", () -> c.search, v -> c.search = v));
        page.option(
                toggle(
                                mod,
                                "steinchat.rightClickMenu",
                                () -> c.rightClickMenu,
                                v -> c.rightClickMenu = v)
                        .describe(Lang.tr("steinchat.rightClickMenu.about")));
        page.option(
                Option.key(Lang.tr("key.steinchat.peek"), mod.peekKey::key, mod.peekKey::setKey));

        page.section(Lang.tr("steinchat.section.shown"));
        page.option(
                toggle(
                                mod,
                                "steinchat.removeSymbols",
                                () -> c.removeSymbols,
                                v -> c.removeSymbols = v)
                        .describe(Lang.tr("steinchat.removeSymbols.about")));
        page.option(
                toggle(
                                mod,
                                "steinchat.hideServer",
                                () -> c.hideServer,
                                v -> {
                                    c.hideServer = v;
                                    mod.filter();
                                })
                        .describe(Lang.tr("steinchat.hideServer.about")));

        page.section(Lang.tr("steinchat.section.mentions"));
        page.option(toggle(mod, "steinchat.mentions", () -> c.mentions, v -> c.mentions = v));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.mentionName"),
                                () -> c.mentionName,
                                v -> {
                                    c.mentionName = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.mentions));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.mentionServer"),
                                () -> c.mentionServer,
                                v -> {
                                    c.mentionServer = v;
                                    mod.save();
                                })
                        .describe(Lang.tr("steinchat.mentionServer.about"))
                        .visibleWhen(() -> c.mentions));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.mentionSound"),
                                () -> c.mentionSound,
                                v -> {
                                    c.mentionSound = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.mentions));
        page.option(
                Option.color(
                                INDENT + Lang.tr("steinchat.mentionColor"),
                                () -> c.mentionColor,
                                v -> {
                                    c.mentionColor = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.mentions));
        page.option(
                Option.toggle(
                                INDENT + Lang.tr("steinchat.mentionRegex"),
                                () -> c.mentionRegex,
                                v -> {
                                    c.mentionRegex = v;
                                    mod.save();
                                })
                        .visibleWhen(() -> c.mentions));
        page.screen(Lang.tr("steinchat.words.add"), parent -> new WordsScreen(parent, mod));
        page.items(
                () -> words(mod),
                w -> {
                    c.mentionWords.remove(w.startsWith("§c") ? w.substring(2) : w);
                    mod.save();
                },
                Lang.tr("steinchat.words.none"),
                true);
        page.option(
                Option.action(
                                Lang.tr("steinchat.notMentions"),
                                () -> Lang.tr("steinchat.notMentions.forget", learned(c)),
                                () -> {
                                    c.notMentions.clear();
                                    mod.save();
                                })
                        .visibleWhen(() -> learned(c) > 0));

        page.restore(
                () -> {
                    ChatConfig d = new ChatConfig();
                    c.stack = d.stack;
                    c.stackSeconds = d.stackSeconds;
                    c.stackConsecutive = d.stackConsecutive;
                    c.stackStyle = d.stackStyle;
                    c.history = d.history;
                    c.sessionDivider = d.sessionDivider;
                    c.historyLimit = d.historyLimit;
                    c.timestamps = d.timestamps;
                    c.stampMode = d.stampMode;
                    c.clock24 = d.clock24;
                    c.stampSeconds = d.stampSeconds;
                    c.safeClicks = d.safeClicks;
                    c.clickHint = d.clickHint;
                    c.shiftEnter = d.shiftEnter;
                    c.copyButton = d.copyButton;
                    c.search = d.search;
                    c.mentions = d.mentions;
                    c.mentionName = d.mentionName;
                    c.mentionRegex = d.mentionRegex;
                    c.mentionSound = d.mentionSound;
                    c.mentionColor = d.mentionColor;
                    c.mentionServer = d.mentionServer;
                    c.rightClickMenu = d.rightClickMenu;
                    c.removeSymbols = d.removeSymbols;
                    c.hideServer = d.hideServer;
                    // the words and the lines marked "not a mention" are the player's data, not
                    // options: they have their own buttons
                    mod.save();
                    mod.filter();
                    mod.peekKey.setKey(Keys.KEY_NONE);
                });
    }

    /** How many lines were marked "not a mention", on every server. */
    private static int learned(ChatConfig c) {
        int n = 0;
        for (List<String> shapes : c.notMentions.values()) {
            n += shapes.size();
        }
        return n;
    }

    /** The mention words, the invalid patterns marked in red. */
    private static List<String> words(SteinChat mod) {
        List<String> invalid = mod.mentions().invalid;
        List<String> out = new ArrayList<>(mod.config().mentionWords.size());
        for (String w : mod.config().mentionWords) {
            out.add(invalid.contains(w) ? "§c" + w : w);
        }
        return out;
    }
}
