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
import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.ModConfig;
import dev.xavier.stein.loader.api.ModContext;
import dev.xavier.stein.loader.api.Page;
import dev.xavier.stein.loader.api.Players;
import dev.xavier.stein.loader.api.Screens;
import dev.xavier.stein.loader.api.Server;
import dev.xavier.stein.loader.api.SteinMod;
import dev.xavier.stein.loader.api.event.ChatClick;
import dev.xavier.stein.loader.api.event.ChatLineAdded;
import dev.xavier.stein.loader.api.event.ChatReceived;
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
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Chat: repeated messages stacked, the chat of each server kept across sessions, timestamps, safe
 * clicks, Shift+Enter, copy and search in the open chat, a key to peek at the chat, and mentions.
 *
 * <p>Every message passes through {@link #line} once, in this order: stacking (on the text as it
 * came), the timestamp, the symbols left out, who wrote it ({@link Author}) and the mention
 * highlight, then the history records what entered (with the symbols). What enters is a {@link
 * Line}. Nothing here sends the chat anywhere: the history is a file on the player's machine.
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

    /** The next chat line comes from the server (set by ChatReceived, read by ChatLineAdded). */
    private boolean fromServer;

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
        // last of all listeners: a message another mod cancels never reaches it
        Events.on(ChatReceived.class, Integer.MAX_VALUE, e -> fromServer = e.type() != 2);
        Events.on(
                ChatLineAdded.class,
                e -> {
                    boolean server = fromServer;
                    fromServer = false;
                    if (e.id() == 0) { // a message replaced in place (a status line) is left alone
                        e.message(line(e.message(), server));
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
        filter();
    }

    /**
     * What the chat shows: the server's messages hidden (an option) and the search. Asked again by
     * the chat only when messages change.
     */
    void filter() {
        boolean hide = config().hideServer;
        String q = overlay.query();
        if (!hide && q.isEmpty()) {
            Chat.setFilter(null);
            return;
        }
        Chat.setFilter(
                m ->
                        !(hide && m instanceof Line l && l.fromServer)
                                && (q.isEmpty()
                                        || ChatText.plain(m).toLowerCase(Locale.ROOT).contains(q)));
    }

    private void tick() {
        boolean inWorld = Entities.self() != null;
        boolean peek = inWorld && !Screens.isOpen() && held(peekKey.key());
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

    /**
     * Is the key held right now? Read from the keyboard (or mouse) itself, not from the game's key
     * state: the game lets go of a key's state on its own at times (focus changes, screens), and a
     * held peek must not blink.
     */
    private static boolean held(int key) {
        if (key > 0) {
            return Keys.isDown(key);
        }
        return key < 0 && Keys.isMouseDown(key + 100);
    }

    private void joined() {
        stacker.reset();
        if (config().history) {
            history.join(History.key(Account.name(), place()), config(), this::restored);
        }
    }

    /** A saved message coming back into the chat: shown as a new one would be. */
    private Object restored(Object saved) {
        IChatComponent base = (IChatComponent) saved;
        Line out = new Line(base);
        out.appendSibling(config().removeSymbols ? Symbols.strip(base) : base);
        String plain = ChatText.plain(base);
        Author a = Author.of(base, plain, online());
        out.fromServer = !a.player() && !mentions.names(plain, a, Account.name());
        return out;
    }

    /** The nicks in the Tab list, in lower case. */
    private static Set<String> online() {
        Set<String> out = new HashSet<>();
        for (String n : Players.online()) {
            out.add(n.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** This server's address, or the local world's folder. */
    static String place() {
        String address = Server.address();
        if (!address.isEmpty()) {
            return address;
        }
        IntegratedServer local = Minecraft.getMinecraft().getIntegratedServer();
        return local == null ? "local" : "world-" + local.getFolderName();
    }

    /**
     * A new message entering the chat: what the chat shows instead.
     *
     * @param server the message came from the server (not from the game or a mod)
     */
    private IChatComponent line(IChatComponent message, boolean server) {
        ChatConfig c = config();
        long now = System.currentTimeMillis();
        String key = ChatText.formatted(message);
        int count = c.stack ? stacker.arrive(key, now, c) : 1;
        Line out = new Line(message);
        IChatComponent stamp = null;
        if (c.timestamps && c.stampMode == ChatConfig.STAMP_ALWAYS) {
            stamp = new ChatComponentText(Stamps.prefix(now, c));
            out.appendSibling(stamp);
        }
        out.appendSibling(c.removeSymbols ? Symbols.strip(message) : message);
        if (count > 1) {
            out.count = new ChatComponentText(Stacker.countText(count, c.stackStyle));
            out.appendSibling(out.count);
        }
        String plain = ChatText.plain(message);
        String name = Account.name();
        Set<String> online = online();
        Author author = Author.of(message, plain, online);
        if (c.mentions && mentions.matches(plain, author, name, online, c, place())) {
            out.mention = true;
            Chat.setHighlight(out, 0x60000000 | (Colors.rgb(c.mentionColor) & 0xFFFFFF));
            if (c.mentionSound && count == 1) {
                Game.playSound(MENTION_SOUND, MENTION_PITCH);
            }
        }
        // private messages count as a player's; the player's own name keeps a line in view
        out.fromServer =
                server && !author.player() && !out.mention && !mentions.names(plain, author, name);
        if (c.stack) {
            stacker.remember(key, out, now, count);
        }
        if (c.history) {
            history.record(
                    out,
                    saved(out, stamp, message),
                    now,
                    c.stack ? stacker.removed : null,
                    c.historyLimit);
        }
        return out;
    }

    /** What the history saves for a line: as shown, but with the symbols. */
    private static IChatComponent saved(Line line, IChatComponent stamp, IChatComponent message) {
        for (IChatComponent part : line.getSiblings()) {
            if (part == message) {
                return line; // the message itself is shown: nothing was left out
            }
        }
        IChatComponent out = new ChatComponentText("");
        if (stamp != null) {
            out.appendSibling(stamp.createCopy());
        }
        out.appendSibling(message.createCopy());
        if (line.count != null) {
            out.appendSibling(line.count.createCopy());
        }
        return out;
    }

    /** The menu's "Copy": the message as it came, without colors (no time, no count). */
    void copy(Object message) {
        Object original = message instanceof Line l ? l.original : message;
        GuiScreen.setClipboardString(ChatText.plain(original));
        Chat.actionBar(Lang.tr("steinchat.copied"));
    }

    /** The menu's "Not a mention": the highlight goes, and lines of its shape are ignored here. */
    void notMention(Line line) {
        String plain = ChatText.plain(line.original);
        Set<String> online = online();
        Author author = Author.of(line.original, plain, online);
        Mentions.learn(config(), place(), plain, Account.name(), author.nick, online);
        save();
        line.mention = false;
        Chat.setHighlight(line, 0);
        Chat.actionBar(Lang.tr("steinchat.notMention.done"));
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
    public void onResume() {
        filter();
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
