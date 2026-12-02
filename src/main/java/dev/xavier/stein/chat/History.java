/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.chat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.xavier.stein.loader.api.Chat;
import dev.xavier.stein.loader.api.Lang;
import dev.xavier.stein.loader.api.Log;
import dev.xavier.stein.loader.api.Tasks;
import dev.xavier.stein.loader.api.helpers.ChatText;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The chat of each server, saved per account in {@code config/steinchat/history/<account>@<server>
 * .json}, and put back when the player joins that server again (as already read: the messages do
 * not pop up on the closed chat), below a line with the date of the new session.
 *
 * <p>The files stay on the player's machine; nothing is sent anywhere. Saving is at most every
 * {@link #SAVE_EVERY_MILLIS}, on leaving and at the game's close; the file is written off the game
 * thread (from a copy) and replaced in one move, so a crash leaves the old one.
 */
final class History {

    private static final long SAVE_EVERY_MILLIS = 30_000;

    /** A message as saved: the game's JSON and when it arrived. */
    private static final class Saved {
        final Object message;
        final String json;
        final long time;

        Saved(Object message, String json, long time) {
            this.message = message;
            this.json = json;
            this.time = time;
        }
    }

    private final File dir;
    private final Log log;

    /** The current server's file name (account@server), or null outside a world. */
    private String key;

    private final ArrayList<Saved> entries = new ArrayList<>();
    private boolean dirty;
    private long savedAt;

    History(File dir, Log log) {
        this.dir = dir;
        this.log = log;
    }

    /** The file name for this account on this server or world: only safe characters. */
    static String key(String account, String place) {
        String k = (account + "@" + place).toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(k.length());
        for (int i = 0; i < k.length() && out.length() < 120; i++) {
            char ch = k.charAt(i);
            boolean safe =
                    (ch >= 'a' && ch <= 'z')
                            || (ch >= '0' && ch <= '9')
                            || ch == '.'
                            || ch == '-'
                            || ch == '_'
                            || ch == '@';
            out.append(safe ? ch : '_');
        }
        return out.toString();
    }

    /** Is a server's history open (the player is in a world)? */
    boolean active() {
        return key != null;
    }

    /**
     * The player joined: the chat now holds this server's history. Joining the same server again
     * without leaving the world (a proxy moving the player) keeps the chat as it is.
     */
    void join(String newKey, ChatConfig c, Function<Object, Object> shown) {
        if (newKey.equals(key)) {
            return;
        }
        leave();
        key = newKey;
        entries.clear();
        Chat.clear();
        for (Saved s : load(file(newKey), c.historyLimit)) {
            Object saved = ChatText.fromJson(s.json);
            if (saved != null) {
                Object message = shown.apply(saved);
                Chat.addOld(message, s.time);
                entries.add(new Saved(message, s.json, s.time));
            }
        }
        if (c.sessionDivider) {
            long now = System.currentTimeMillis();
            Object divider =
                    ChatText.text("§8§m          §r §7" + Stamps.date(now) + " §8§m          ");
            Chat.addOld(divider, now);
            entries.add(new Saved(divider, ChatText.toJson(divider), now));
            dirty = true;
        }
        savedAt = System.currentTimeMillis();
    }

    /**
     * A message entered the chat.
     *
     * @param message the message as the chat holds it
     * @param saved what goes into the file (the message with its symbols)
     * @param removed the older copy it stacked over, or null
     */
    void record(Object message, Object saved, long time, Object removed, int limit) {
        if (key == null) {
            return;
        }
        if (removed != null) {
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (entries.get(i).message == removed) {
                    entries.remove(i);
                    break;
                }
            }
        }
        entries.add(new Saved(message, ChatText.toJson(saved), time));
        while (entries.size() > limit) {
            entries.remove(0);
        }
        dirty = true;
    }

    /** Every tick: saves when something changed and enough time passed. */
    void tick() {
        if (dirty && System.currentTimeMillis() - savedAt >= SAVE_EVERY_MILLIS) {
            save(false);
        }
    }

    /** The player left the world: saves and closes the history. */
    void leave() {
        save(false);
        key = null;
        entries.clear();
    }

    /** Saves now; {@code here} writes on this thread (the game's close). */
    void save(boolean here) {
        if (key == null || !dirty) {
            return;
        }
        dirty = false;
        savedAt = System.currentTimeMillis();
        JsonArray array = new JsonArray();
        for (Saved s : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("t", s.time);
            o.addProperty("c", s.json);
            array.add(o);
        }
        String text = array.toString();
        File file = file(key);
        if (here) {
            write(file, text);
        } else {
            Tasks.background(() -> write(file, text));
        }
    }

    private File file(String k) {
        return new File(new File(dir, "history"), k + ".json");
    }

    private void write(File file, String text) {
        try {
            Files.createDirectories(file.getParentFile().toPath());
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
            Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            log.info("chat history not saved: " + e);
        }
    }

    private List<Saved> load(File file, int limit) {
        List<Saved> out = new ArrayList<>();
        if (!file.isFile()) {
            return out;
        }
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            JsonArray array = new JsonParser().parse(text).getAsJsonArray();
            int from = Math.max(0, array.size() - limit);
            for (int i = from; i < array.size(); i++) {
                JsonElement e = array.get(i);
                if (e.isJsonObject()) {
                    JsonObject o = e.getAsJsonObject();
                    out.add(new Saved(null, o.get("c").getAsString(), o.get("t").getAsLong()));
                }
            }
        } catch (IOException | RuntimeException e) {
            log.info("chat history unreadable, starting a new one: " + e);
        }
        return out;
    }

    /** Erases every saved history (the Panel's button). */
    void eraseAll() {
        entries.clear();
        dirty = false;
        File[] files = new File(dir, "history").listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().endsWith(".json") && !f.delete()) {
                    log.info("could not erase " + f.getName());
                }
            }
        }
        Chat.print(Lang.tr("steinchat.history.erased"));
    }
}
