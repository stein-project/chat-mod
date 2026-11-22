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
import dev.xavier.stein.loader.api.Option;
import dev.xavier.stein.loader.api.Page;
import dev.xavier.stein.loader.api.Screens;
import dev.xavier.stein.loader.api.Server;
import dev.xavier.stein.loader.api.SteinMod;

import net.minecraft.client.Minecraft;
import net.minecraft.server.integrated.IntegratedServer;

/**
 * Chat: repeated messages stacked, the chat of each server kept across sessions, timestamps, safe
 * clicks, Shift+Enter, copy and search in the open chat, a key to peek at the chat, and mentions.
 *
 * <p>Every message passes through {@link #onChatLine} once, in this order: stacking (on the text as
 * it came), the timestamp, the mention highlight, then the history records what entered. Nothing
 * here sends the chat anywhere: the history is a file on the player's machine.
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

    @Override
    public void afterStartGame() {
        config = ctx.config(ChatConfig.class);
        config().normalize();
        peekKey = Keys.bind("key.steinchat.peek", Keys.KEY_NONE, CATEGORY);
        history = new History(ctx.folder(), ctx.log());
        Chat.setLimit(config().historyLimit);
    }

    @Override
    public void onTickEnd() {
        if (config == null) {
            return;
        }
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

    @Override
    public void onJoinGame() {
        if (config == null) {
            return;
        }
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

    @Override
    public Object onChatLine(Object message, int id) {
        if (config == null || id != 0) {
            return message; // a message replaced in place (a server's status line) is left alone
        }
        ChatConfig c = config();
        long now = System.currentTimeMillis();
        String key = Chat.formatted(message);
        Object out = message;
        int count = c.stack ? stacker.arrive(key, now, c) : 1;
        if (count > 1) {
            out = Chat.append(out, Stacker.countText(count, c.stackStyle));
        }
        if (c.timestamps && c.stampMode == ChatConfig.STAMP_ALWAYS) {
            out = Chat.append(Stamps.prefix(now, c), out);
        }
        if (c.mentions && mentions.matches(Chat.plain(message), Account.name(), c)) {
            Chat.setHighlight(out, 0x60000000 | (Option.rgb(c.mentionColor) & 0xFFFFFF));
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

    @Override
    public void onChatRowDrawn(Object message, int x, int y, int width, int alpha) {
        if (config != null) {
            overlay.row(message, x, y, width);
        }
    }

    @Override
    public void afterDrawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {
        if (config != null && Screens.kind(screen) == Screens.Kind.CHAT) {
            overlay.afterDraw(screen, mouseX, mouseY);
        }
    }

    @Override
    public boolean onGuiKey(Object screen, char c, int key) {
        return config != null && Screens.kind(screen) == Screens.Kind.CHAT && overlay.key(c, key);
    }

    @Override
    public boolean onGuiMouseInput(Object screen) {
        return config != null && Screens.kind(screen) == Screens.Kind.CHAT && overlay.mouse();
    }

    @Override
    public boolean onChatClick(Object screen, Object component) {
        if (config == null || !config().safeClicks || Keys.isShiftDown()) {
            return false; // Shift+click puts the text's insertion in the field, as in the game
        }
        if (!"run_command".equals(Chat.clickAction(component))) {
            return false; // links already ask (the game's prompt), suggestions only fill the field
        }
        Screens.open(new ConfirmScreen(screen, component, Chat.clickValue(component)));
        return true;
    }

    @Override
    public String onSendChat(String message) {
        mentions.sent(message);
        return message;
    }

    @Override
    public void onDisconnected(String address, String reason) {
        if (history != null) {
            history.leave();
        }
    }

    @Override
    public void onShutdown() {
        if (history != null) {
            history.save(true);
        }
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
