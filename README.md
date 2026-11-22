# Chat

A [Stein Loader](https://github.com/Stein-Project) mod for Minecraft 1.8.9: a better chat on any server. Every
feature starts off, so the chat looks like the game's until you turn something on in the Panel (right Shift).

- **Stack repeated messages**: the same message again within a time window (60 s by default, or only when it comes
  right after) replaces the older one with a count, `message (x3)`.
- **Keep each server's chat**: the chat of every server (and singleplayer world) is saved per account and comes back
  when you join it again, below a line with the date of the new session. Up to 1000 messages (the game keeps 100).
- **Timestamps**: before every message, or only next to the message under the mouse; 24 or 12 hours, with or
  without seconds.
- **Safe clicks**: a text that runs a command asks first and shows the command; the open chat can also say what a
  click on the text under the mouse does (run, type, open a link or a file).
- **Shift+Enter** sends and keeps the chat open.
- **Copy and search**: a copy button at the end of the message under the mouse, and a search field (Ctrl+F) that
  shows only the matching messages.
- **Peek**: hold a key (none by default) to see the open chat's view without opening the input.
- **Mentions**: your name and your own words (or regular expressions) highlighted, with an optional sound.

Nothing is sent anywhere: the history is a file on your computer (`config/steinchat/history`), and the Panel can
erase it.

The chat's input is limited to 100 characters by the game's protocol (the server refuses longer messages), so Chat
does not change it.

## Building

You need **JDK 25 or newer**.
The [Stein SDK](https://github.com/Stein-Project/sdk) Gradle plugin prepares Minecraft 1.8.9 for compiling the
first time, from your own installation or from Mojang.

```sh
./gradlew build            # build/libs/Chat.steinmod (also checks the formatting)
./gradlew spotlessApply    # format the code (google-java-format, AOSP style) and add the licence header
./gradlew installMod       # build and copy into .minecraft/mods
```

Before a Stein SDK release, build against a local SDK: in a clone of [sdk](https://github.com/Stein-Project/sdk) run
`./gradlew build publishPlugin`, then here `./gradlew build -Pstein.sdkDir=<path to that clone>`.

## Licence

Chat is licensed under the [Mozilla Public License 2.0](LICENSE). Third-party notices are in [NOTICE](NOTICE).
The Stein name and logo are not covered by the licence: see the
[trademark policy](https://github.com/Stein-Project/.github/blob/main/TRADEMARK.md).

Stein is not an official Minecraft product. It is not approved by or associated with Mojang or Microsoft.

Created by [Breno Xavier](https://github.com/brenoxavier).
