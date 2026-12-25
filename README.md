# MP6

A client-side Fabric mod for Minecraft 26.3 that shows what is playing on your computer: cover,
title, artist, time, synced lyrics and a music visualiser. Windows only.

- Needs Fabric Loader 0.20.1 or newer and Fabric API for 26.3.
- Press M or type /mp6 for the settings. "Move on screen" places and resizes it.
- Twelve themes from Goopendium, each with its own animated edge.
- Open chat to use the player with the mouse: buttons, volume, progress bar, and scrolling over the lyrics to time them.
- Four layouts, karaoke, a song pop-up, a theme of your own to share as a code, and song history. Everything has its own switch.
- Keeps out of the way of the player list, scoreboard, boss bars, chat and the rest of the HUD: it moves or shrinks to fit, and steps aside while Tab is held. "Keep clear of the HUD" turns that off.
- Volume is the music app's own, in Windows' volume mixer. "Quieter when it matters" lowers it for a moment and puts it back.
- Lyrics come from lrclib.net, which is sent the song's title, artist, album and length. Turn off Lyrics and Karaoke mode to stop that.
- Song history and lyric timings stay in config/mediaplayer-songs.json on your computer.
- Updates itself from its GitHub releases: a new version is fetched while you play and used from the next start. "Update automatically" turns that off.
- Build with `gradlew build` (Java 25). The jar lands in build/libs.

Split out of Goopendium. Parts come from Endsight, released under the Unlicense; see LICENSE.