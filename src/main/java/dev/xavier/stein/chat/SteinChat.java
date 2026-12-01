/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import dev.xavier.stein.loader.api.Account;
import dev.xavier.stein.loader.api.Chat;
import dev.xavier.stein.loader.api.Entities;
import dev.xavier.stein.loader.api.Game;
import dev.xavier.stein.loader.api.Keys;
import dev.xavier.stein.loader.api.ModConfig;
import dev.xavier.stein.loader.api.ModContext;
import dev.xavier.stein.loader.api.Page;
import dev.xavier.stein.loader.api.Screens;
import dev.xavier.stein.loader.api.Server;
import dev.xavier.stein.loader.api.SteinMod;
import dev.xavier.stein.loader.api.event.ChatClick;
import dev.xavier.stein.loader.api.event.ChatLineAdded;
import dev.xavier.stein.loader.api.event.ChatRowDraw;
import dev.xavier.stein.loader.api.event.ChatSend;
import dev.xavier.stein.loader.api.event.ClientTick;
import dev.xavier.stein.loader.api.event.Events;
import dev.xavier.stein.loader.api.event.GameStarted;
import dev.xavier.stein.loader.api.event.GameStopping;
import dev.xavier.stein.loader.api.event.ScreenDraw;
import dev.xavier.stein.loader.api.event.ScreenKey;
import dev.xavier.stein.loader.api.event.ScreenMouse;
import dev.xavier.stein.loader.api.event.ServerJoined;
import dev.xavier.stein.loader.api.event.ServerLeft;
import dev.xavier.stein.loader.api.helpers.ChatText;
import dev.xavier.stein.loader.api.helpers.Colors;

import net.minecraft.client.Minecraft;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.IChatComponent;

/**
 * Chat: repeated messages stacked, the chat of each server kept across sessions, timestamps, safe
 * clicks, Shift+Enter, copy and search in the open chat, a key to peek at the chat, and mentions.
 *
 * <p>Every message passes through {@link #line} once, in this order: stacking (on the text as it
 * came), the timestamp, the mention highlight, then the history records what entered. Nothing here
 * sends the chat anywhere: the history is a file on the player's machine.
 */
public final class SteinChat implements SteinMod {

    static final String MOD_ID = "steinchat";

    private static final String CATEGORY = "key.categories.steinchat";

    private static final String MENTION_SOUND = "note.pling";

    private static final float MENTION_PITCH = 1.6F;

    private final ModContext ctx = ModContext.of(this);

    private ModConfig<ChatConfig> config;

    Keys.Binding peekKey;

    private final Stacker stacker = new Stacker();
    private final Mentions mentions = new Mentions();
    private final ChatOverlay overlay = new ChatOverlay(this);
    History history;

    private boolean peeking;
    private boolean chatWasOpen;

    ChatConfig config() {
        return config.get();
    }

    void save() {
        config.save();
        Chat.setLimit(config().historyLimit);
    }

    Mentions mentions() {
        return mentions;
    }

    public SteinChat() {
        // The rest starts with the game: the options and keys need it, and listeners registered
        // from a listener of the mod count for the mod (profiler, server turning it off).
        Events.on(GameStarted.class, e -> start());
    }

    private void start() {
        config = ctx.config(ChatConfig.class);
        config().normalize();
        peekKey = Keys.bind("key.steinchat.peek", Keys.KEY_NONE, CATEGORY);
        history = new History(ctx.folder(), ctx.log());
        Chat.setLimit(config().historyLimit);

        Events.on(ClientTick.End.class, e -> tick());
        Events.on(ServerJoined.class, e -> joined());
        Events.on(
                ChatLineAdded.class,
                e -> {
                    if (e.id() == 0) { // a message replaced in place (a status line) is left alone
                        e.message((IChatComponent) line(e.message()));
                    }
                });
        Events.on(ChatRowDraw.class, e -> overlay.row(e.message(), e.x(), e.y(), e.width()));
        Events.on(
                ScreenDraw.Post.class,
                e -> {
                    if (Screens.kind(e.screen()) == Screens.Kind.CHAT) {
                        overlay.afterDraw(e.screen(), e.mouseX(), e.mouseY());
                    }
                });
        Events.on(
                ScreenKey.Pre.class,
                e -> {
                    if (Screens.kind(e.screen()) == Screens.Kind.CHAT
                            && overlay.key(e.character(), e.key())) {
                        e.cancel();
                    }
                });
        Events.on(
                ScreenMouse.Pre.class,
                e -> {
                    if (Screens.kind(e.screen()) == Screens.Kind.CHAT
                            && overlay.mouse(e.button(), e.down())) {
                        e.cancel();
                    }
                });
        Events.on(
                ChatClick.class,
                e -> {
                    if (click(e.screen(), e.component())) {
                        e.cancel();
                    }
                });
        Events.on(ChatSend.class, e -> mentions.sent(e.message()));
        Events.on(
                ServerLeft.class,
                e -> {
                    if (e.reason() != null) { // the disconnect screen; leaving the world: tick()
                        history.leave();
                    }
                });
        Events.on(GameStopping.class, e -> history.save(true));
    }

    private void tick() {
        boolean inWorld = Entities.self() != null;
        boolean peek = inWorld && !Screens.isOpen() && peekKey.isDown();
        if (peek != peeking) {
            peeking = peek;
            Chat.setPeek(peek);
        }
        boolean open = Chat.isOpen();
        if (chatWasOpen && !open) {
            overlay.closed();
        }
        chatWasOpen = open;
        if (!inWorld && history.active()) {
            history.leave();
            stacker.reset();
        }
        history.tick();
    }

    private void joined() {
        stacker.reset();
        if (config().history) {
            history.join(History.key(Account.name(), place()), config());
        }
    }

    /** This server's address, or the local world's folder. */
    private static String place() {
        String address = Server.address();
        if (!address.isEmpty()) {
            return address;
        }
        IntegratedServer local = Minecraft.getMinecraft().getIntegratedServer();
        return local == null ? "local" : "world-" + local.getFolderName();
    }

    /** A new message entering the chat: what the chat shows instead. */
    private Object line(Object message) {
        ChatConfig c = config();
        long now = System.currentTimeMillis();
        String key = ChatText.formatted(message);
        Object out = message;
        int count = c.stack ? stacker.arrive(key, now, c) : 1;
        if (count > 1) {
            out = ChatText.append(out, Stacker.countText(count, c.stackStyle));
        }
        if (c.timestamps && c.stampMode == ChatConfig.STAMP_ALWAYS) {
            out = ChatText.append(Stamps.prefix(now, c), out);
        }
        if (c.mentions && mentions.matches(ChatText.plain(message), Account.name(), c)) {
            Chat.setHighlight(out, 0x60000000 | (Colors.rgb(c.mentionColor) & 0xFFFFFF));
            if (c.mentionSound && count == 1) {
                Game.playSound(MENTION_SOUND, MENTION_PITCH);
            }
        }
        if (c.stack) {
            stacker.remember(key, out, now, count);
        }
        if (c.history) {
            history.record(out, now, c.stack ? stacker.removed : null, c.historyLimit);
        }
        return out;
    }

    /** A click on a chat text; true when the mod asks first (the game does nothing yet). */
    private boolean click(Object screen, Object component) {
        if (!config().safeClicks || Keys.isShiftDown()) {
            return false; // Shift+click puts the text's insertion in the field, as in the game
        }
        if (!"run_command".equals(ChatText.clickAction(component))) {
            return false; // links already ask (the game's prompt), suggestions only fill the field
        }
        Screens.open(new ConfirmScreen(screen, component, ChatText.clickValue(component)));
        return true;
    }

    @Override
    public void onSuspend() {
        Chat.setPeek(false);
        Chat.setFilter(null);
        peeking = false;
    }

    @Override
    public void onPage(Page page) {
        ChatPage.build(this, page);
    }
}
