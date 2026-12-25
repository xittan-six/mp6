package co.goop.mediaplayer.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What is playing on this computer, read from Windows' own media controls: the same
 * information as the box over the volume slider, so it works for Spotify, a browser tab,
 * or any other player that shows there, with no account or key.
 *
 * Java cannot reach those controls itself, so a small PowerShell script runs beside the
 * game, asks Windows twice a second and prints one line of JSON each time. The album art
 * is written to a PNG in a temporary folder. Commands (play, seek, volume) go the other way
 * as small numbered files the script picks up in order. The script quits on its own once the
 * game is gone, so a crash never leaves it running, or your music turned down.
 */
final class MediaSource {

    private MediaSource() { }

    /**
     * What this app lets us do. shuffle: 1 on, 0 off, -1 not offered. repeat: 0 off, 1 one song,
     * 2 all, -1 not offered. volume: the app's own, 0 to 100, or -1 while it makes no sound.
     */
    record Caps(boolean seek, boolean next, boolean prev, int shuffle, int repeat, int volume) { }

    /** One reading. status is Windows' own: 4 playing, 5 paused, anything else idle. */
    record Now(String title, String artist, String album, String app, int status,
               long position, long duration, long readAt, String art, Caps caps, List<String> apps) {
        boolean playing() { return status == 4; }
        boolean active() { return status == 4 || status == 5; }
        String key() { return title + "\u0000" + artist; }
    }

    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    private static final Path DIR = Path.of(System.getProperty("java.io.tmpdir"), "media-player-mod");

    private static volatile Now now;
    private static Process process;
    private static int runs, commands;
    private static String run = "";
    /** The app asked for by name last, so it is asked for once. */
    private static String picked = "";
    static volatile String lastCommand = "";
    private static long nextStart, startedAt;
    /** When the reader last said anything, which it does several times a second unless it is stuck. */
    private static volatile long heardAt;
    /** Where the last reading put its position, so time keeps moving between readings. */
    private static volatile long basePos, baseAt;
    private static long lastPos = -1, lastUpd = -1;

    static Now now() { return now; }

    /** The position right now: Windows only updates it now and then, so it is carried forward while playing. */
    static long position() {
        Now n = now;
        if (n == null) return 0;
        long p = basePos + (n.playing() ? System.currentTimeMillis() - baseAt : 0);
        return n.duration() > 0 ? Math.max(0, Math.min(n.duration(), p)) : Math.max(0, p);
    }

    /** Keep the reader running while wanted; called every tick. */
    static synchronized void keep(boolean wanted) {
        if (!WINDOWS) return;
        if (!wanted) { stop(); return; }
        long t = System.currentTimeMillis();
        if (process != null && process.isAlive()) {
            if (t < (heardAt >= startedAt ? heardAt + 10_000 : startedAt + 30_000)) return;
            System.err.println("[MP6] media reader stopped answering, starting it again");
            process.destroy();
            process = null;
            now = null;
            nextStart = 0;
        }
        if (t < nextStart) return;
        nextStart = t + 15_000;     // a failed start is not retried every tick
        startedAt = t;
        start();
    }

    static synchronized void stop() {
        Process p = process;
        if (p != null && p.isAlive()) {
            // Asked rather than killed, so it can put the volume back first; killed if it does not listen.
            command("quit");
            Thread end = new Thread(() -> {
                try { Thread.sleep(6000); } catch (InterruptedException ignored) { }
                p.destroy();
            }, "MP6 reader stop");
            end.setDaemon(true);
            end.start();
        }
        process = null;
        now = null;
        nextStart = 0;
    }

    /** toggle, next, prev, shuffle, repeat, "seek ms", "vol 0-100", "app id", "duck 0-100" or quit. */
    static synchronized void command(String word) {
        lastCommand = word;
        if (!WINDOWS || process == null) return;
        try {
            Files.createDirectories(DIR);
            String name = String.format(Locale.ROOT, "%s-%08d.txt", run, ++commands);
            // Written under another name first, so the script never reads half of one.
            Path tmp = DIR.resolve("tmp-" + name);
            Files.writeString(tmp, word, StandardCharsets.UTF_8);
            Files.move(tmp, DIR.resolve("cmd-" + name), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ignored) {
            // No folder to write to: the button simply does nothing.
        }
    }

    static void seek(long ms) {
        Now n = now;
        if (n == null) return;
        basePos = Math.max(0, Math.min(n.duration(), ms));
        baseAt = System.currentTimeMillis();
        command("seek " + basePos);
    }

    /** Asks for the app the player is set to, if it is there and not already the one shown. */
    private static void pick(String current, List<String> apps) {
        String want = MediaPlayer.wantedApp(), id = "";
        if (!want.isEmpty())
            for (String a : apps) if (MediaPlayer.appName(a).equals(want)) id = a;
        if (id.equals(picked)) return;
        picked = id;
        command("app " + id);
    }
    private static void start() {
        try {
            Files.createDirectories(DIR);
            Path script = DIR.resolve("media.ps1");
            Files.writeString(script, SCRIPT, StandardCharsets.UTF_8);
            run = ProcessHandle.current().pid() + "-" + ++runs;
            picked = "";
            Quiet.restarted();
            ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-File", script.toString());
            pb.environment().put("GOOP_RUN", run);
            pb.environment().put("GOOP_MEDIA_DIR", DIR.toString());
            pb.environment().put("GOOP_PARENT", String.valueOf(ProcessHandle.current().pid()));
            pb.redirectErrorStream(false);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process p = pb.start();
            process = p;
            Thread reader = new Thread(() -> read(p), "MP6 reader");
            reader.setDaemon(true);
            reader.start();
        } catch (Exception e) {
            System.err.println("[MP6] media player could not start: " + e);
        }
    }

    private static void read(Process p) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (process != p) return;
                heardAt = System.currentTimeMillis();
                line = line.trim();
                if (!line.startsWith("{")) continue;
                try {
                    accept(JsonParser.parseString(line).getAsJsonObject());
                } catch (RuntimeException ignored) {
                    // A half line while the script was stopping.
                }
            }
        } catch (Exception ignored) {
            // The script ended; keep() starts another.
        }
        if (process == p) now = null;
    }

    private static void accept(JsonObject o) {
        List<String> apps = new ArrayList<>();
        if (o.get("apps") instanceof JsonArray all) for (JsonElement e : all) apps.add(e.getAsString());
        pick(str(o, "app"), apps);
        long t = System.currentTimeMillis();
        // One missed reading is not the music stopping.
        if (num(o, "ok") != 1) { if (now != null && t - now.readAt() > 2000) now = null; return; }
        long pos = num(o, "pos"), upd = num(o, "upd");
        Now n = new Now(str(o, "title"), str(o, "artist"), str(o, "album"), str(o, "app"),
                (int) num(o, "status"), pos, num(o, "end"), t, str(o, "art"),
                new Caps(num(o, "seek") == 1, num(o, "next") == 1, num(o, "prev") == 1,
                        (int) num(o, "shuffle"), (int) num(o, "repeat"), (int) num(o, "vol")), List.copyOf(apps));
        Now was = now;
        // Neither playing nor paused: "changing", for a moment between songs. The last reading stands until it settles.
        if (!n.active() && was != null && was.active() && t - was.readAt() < 2000) return;
        boolean newTrack = was == null || !was.key().equals(n.key());
        // Re-anchor only when Windows actually reported a new position (or anything else
        // changed state); otherwise the carried-forward clock would jump back every read.
        if (newTrack || pos != lastPos || upd != lastUpd || was.status() != n.status()) {
            long age = t - upd;
            boolean trusty = upd > 0 && age >= 0 && age < 10 * 60_000;
            basePos = pos + (n.playing() && trusty ? age : 0);
            baseAt = t;
            lastPos = pos;
            lastUpd = upd;
        }
        now = n;
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static long num(JsonObject o, String k) {
        JsonElement e = o.get(k);
        try {
            return e == null || e.isJsonNull() ? 0 : e.getAsLong();
        } catch (RuntimeException bad) {
            return 0;
        }
    }

    /**
     * The reader. WinRT calls are awaited through AsTask, the usual way from Windows
     * PowerShell. Art is cropped square and saved as a small PNG, because the game reads
     * PNG and players hand out JPEGs; it is retried for a few reads after a track change,
     * since players often attach the cover a moment after the title.
     *
     * Windows' media controls have no volume, so GoopVolume finds the app's own slider in the
     * volume mixer. Turning music down for a moment keeps the real volume in a small file until
     * it is put back, so the next start can put it back if this one was cut off.
     */
    private static final String SCRIPT = """
            $ErrorActionPreference = 'SilentlyContinue'
            try { [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false) } catch { }
            Add-Type -AssemblyName System.Runtime.WindowsRuntime
            Add-Type -AssemblyName System.Drawing
            Add-Type -Language CSharp -TypeDefinition @'
            using System;
            using System.Collections.Generic;
            using System.Diagnostics;
            using System.Runtime.InteropServices;
            using System.Text.RegularExpressions;

            public static class GoopVolume {
              [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumerator { }

              [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IMMDeviceEnumerator {
                [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out IMMDeviceCollection devices);
              }
              [Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IMMDeviceCollection {
                [PreserveSig] int GetCount(out uint count);
                [PreserveSig] int Item(uint index, out IMMDevice device);
              }
              [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IMMDevice {
                [PreserveSig] int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
              }
              [Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IAudioSessionManager2 {
                [PreserveSig] int GetAudioSessionControl(IntPtr id, int flags, out IntPtr control);
                [PreserveSig] int GetSimpleAudioVolume(IntPtr id, int flags, out IntPtr volume);
                [PreserveSig] int GetSessionEnumerator(out IAudioSessionEnumerator sessions);
              }
              [Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IAudioSessionEnumerator {
                [PreserveSig] int GetCount(out int count);
                [PreserveSig] int GetSession(int index, [MarshalAs(UnmanagedType.IUnknown)] out object session);
              }
              [Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IAudioSessionControl2 {
                [PreserveSig] int GetState(out int state);
                [PreserveSig] int GetDisplayName(out IntPtr name);
                [PreserveSig] int SetDisplayName(IntPtr name, IntPtr context);
                [PreserveSig] int GetIconPath(out IntPtr path);
                [PreserveSig] int SetIconPath(IntPtr path, IntPtr context);
                [PreserveSig] int GetGroupingParam(out Guid param);
                [PreserveSig] int SetGroupingParam(IntPtr param, IntPtr context);
                [PreserveSig] int RegisterAudioSessionNotification(IntPtr events);
                [PreserveSig] int UnregisterAudioSessionNotification(IntPtr events);
                [PreserveSig] int GetSessionIdentifier(out IntPtr id);
                [PreserveSig] int GetSessionInstanceIdentifier(out IntPtr id);
                [PreserveSig] int GetProcessId(out uint pid);
              }
              [Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface ISimpleAudioVolume {
                [PreserveSig] int SetMasterVolume(float level, IntPtr context);
                [PreserveSig] int GetMasterVolume(out float level);
              }

              static readonly List<ISimpleAudioVolume> found = new List<ISimpleAudioVolume>();
              static string foundFor = "";
              static readonly Stopwatch age = Stopwatch.StartNew();
              public static int Skip;

              /** Whether a program is the app Windows' media controls call by this id. */
              static bool Same(string id, string program) {
                id = id.ToLowerInvariant();
                program = program.ToLowerInvariant();
                if (program.Length < 3) return false;
                if (id.Contains("zunemusic")) return program == "microsoft.media.player" || program == "music.ui";
                if (program == "firefox" && Regex.IsMatch(id, "^[0-9a-f]{16}$")) return true;
                return id.Contains(program);
              }

              static void Find(string id) {
                if (id == foundFor && age.ElapsedMilliseconds < 2000) return;
                found.Clear();
                foundFor = id;
                age.Restart();
                if (string.IsNullOrEmpty(id)) return;
                IMMDeviceCollection devices;
                if (((IMMDeviceEnumerator)new MMDeviceEnumerator()).EnumAudioEndpoints(0, 1, out devices) < 0) return;
                uint n;
                devices.GetCount(out n);
                for (uint d = 0; d < n; d++) {
                  try {
                    IMMDevice device;
                    object o;
                    IAudioSessionEnumerator sessions;
                    Guid iid = new Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F");
                    if (devices.Item(d, out device) < 0 || device.Activate(ref iid, 23, IntPtr.Zero, out o) < 0) continue;
                    if (((IAudioSessionManager2)o).GetSessionEnumerator(out sessions) < 0) continue;
                    int count;
                    sessions.GetCount(out count);
                    for (int i = 0; i < count; i++) {
                      object s;
                      uint pid;
                      if (sessions.GetSession(i, out s) < 0) continue;
                      ((IAudioSessionControl2)s).GetProcessId(out pid);
                      if (pid == 0 || pid == Skip) continue;
                      try { if (Same(id, Process.GetProcessById((int)pid).ProcessName)) found.Add((ISimpleAudioVolume)s); } catch { }
                    }
                  } catch { }
                }
              }

              public static double Get(string id) {
                Find(id);
                float best = -1;
                foreach (ISimpleAudioVolume v in found) { float l; if (v.GetMasterVolume(out l) >= 0 && l > best) best = l; }
                return best;
              }

              public static void Set(string id, double level) {
                Find(id);
                foreach (ISimpleAudioVolume v in found) v.SetMasterVolume((float)Math.Max(0, Math.Min(1, level)), IntPtr.Zero);
              }
            }
            '@
            $asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
            function Wait-Op($op, [Type]$type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); if ($t.Wait(3000)) { $t.Result } }
            $null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
            $null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
            $null = [Windows.Storage.Streams.IInputStream, Windows.Storage.Streams, ContentType = WindowsRuntime]
            $toStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@([Windows.Storage.Streams.IInputStream]))
            $mgr = Wait-Op ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
            $dir = $env:GOOP_MEDIA_DIR
            $run = $env:GOOP_RUN
            $parent = [int]$env:GOOP_PARENT
            [GoopVolume]::Skip = $parent
            $duckFile = Join-Path $dir "duck-$run.txt"
            Get-ChildItem $dir -File | Where-Object { $_.Name -match '^(art|cmd|tmp)' -and $_.LastWriteTime -lt (Get-Date).AddDays(-1) } | Remove-Item -Force

            $script:s = $null; $script:id = ''; $script:want = ''
            $script:base = $null; $script:volId = ''; $script:duckNow = 100; $script:duckTo = 100

            function Restore-Volume {
              if ($null -ne $script:base) { [GoopVolume]::Set($script:volId, $script:base) }
              $script:base = $null; $script:duckNow = 100
              if ([IO.File]::Exists($duckFile)) { [IO.File]::Delete($duckFile) }
            }

            function Step-Duck {
              if ($null -ne $script:base -and $script:volId -ne $script:id) { Restore-Volume }
              if ($script:duckNow -eq $script:duckTo) {
                if ($script:duckTo -eq 100 -and $null -ne $script:base) { Restore-Volume }
                return
              }
              if ($null -eq $script:base) {
                $v = [GoopVolume]::Get($script:id)
                if ($v -lt 0) { return }
                $script:base = $v; $script:volId = $script:id
                [IO.File]::WriteAllText($duckFile, "$($script:id)|$v")
              }
              if ($script:duckNow -gt $script:duckTo) { $script:duckNow = [Math]::Max($script:duckTo, $script:duckNow - 12) }
              else { $script:duckNow = [Math]::Min($script:duckTo, $script:duckNow + 6) }
              [GoopVolume]::Set($script:volId, $script:base * $script:duckNow / 100)
            }

            # Volumes a reader that was cut off never put back.
            foreach ($f in [IO.Directory]::GetFiles($dir, 'duck-*.txt')) {
              $owner = [int]([IO.Path]::GetFileName($f).Split('-')[1])
              if ($owner -ne $parent -and (Get-Process -Id $owner)) { continue }
              $p = [IO.File]::ReadAllText($f).Split('|')
              if ([GoopVolume]::Get($p[0]) -ge 0) { [GoopVolume]::Set($p[0], [double]$p[1]); [IO.File]::Delete($f) }
            }

            function Run-Commands {
              $did = $false
              foreach ($f in ([IO.Directory]::GetFiles($dir, "cmd-$run-*.txt") | Sort-Object)) {
                $word, $arg = ([IO.File]::ReadAllText($f)).Trim().Split(' ', 2)
                [IO.File]::Delete($f)
                $s = $script:s
                switch ($word) {
                  'quit' { Restore-Volume; Get-ChildItem $dir -Filter "*-$run-*" | Remove-Item -Force; exit }
                  'app' { $script:want = "$arg"; $did = $true }
                  'duck' { $script:duckTo = [int]$arg }
                  'vol' {
                    if ($null -ne $script:base) { $script:base = [int]$arg / 100; [GoopVolume]::Set($script:volId, $script:base * $script:duckNow / 100); [IO.File]::WriteAllText($duckFile, "$($script:volId)|$($script:base)") }
                    else { [GoopVolume]::Set($script:id, [int]$arg / 100) }
                  }
                  default {
                    if ($s) {
                      $did = $true
                      $pb = $s.GetPlaybackInfo()
                      switch ($word) {
                        'toggle' { [void]$s.TryTogglePlayPauseAsync() }
                        'next' { [void]$s.TrySkipNextAsync() }
                        'prev' { [void]$s.TrySkipPreviousAsync() }
                        'seek' { [void]$s.TryChangePlaybackPositionAsync([long]$arg * 10000) }
                        'shuffle' { [void]$s.TryChangeShuffleActiveAsync(-not $pb.IsShuffleActive) }
                        'repeat' {
                          $r = [int]$pb.AutoRepeatMode
                          $r = if ($r -eq 0) { 2 } elseif ($r -eq 2) { 1 } else { 0 }
                          [void]$s.TryChangeAutoRepeatModeAsync($r)
                        }
                      }
                    }
                  }
                }
              }
              $did
            }

            $lastKey = ''; $art = ''; $tries = 0; $n = 0; $loops = 0
            while ($true) {
              $loops++
              if (($loops % 10) -eq 0 -and -not (Get-Process -Id $parent -ErrorAction SilentlyContinue)) { Restore-Volume; exit }
              $script:s = $null
              $all = @($mgr.GetSessions())
              if ($script:want) { foreach ($q in $all) { if ($q.SourceAppUserModelId -eq $script:want) { $script:s = $q } } }
              if (-not $script:s) { $script:s = $mgr.GetCurrentSession() }
              $s = $script:s
              $script:id = if ($s) { $s.SourceAppUserModelId } else { '' }
              $apps = @($all | ForEach-Object { $_.SourceAppUserModelId } | Select-Object -Unique)
              $o = @{ ok = 0; app = $script:id; apps = $apps }
              if ($s) {
                $p = Wait-Op ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
                $tl = $s.GetTimelineProperties()
                $pb = $s.GetPlaybackInfo()
                $c = $pb.Controls
                if ($p) {
                  $key = "$($script:id)|$($p.Title)|$($p.Artist)"
                  if ($key -ne $lastKey) { $lastKey = $key; $art = ''; $tries = 0 }
                  if ($art -eq '' -and $tries -lt 8 -and $p.Thumbnail) {
                    $tries++
                    try {
                      $rs = Wait-Op ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
                      $st = $toStream.Invoke($null, @($rs))
                      $img = [System.Drawing.Image]::FromStream($st)
                      $side = [Math]::Min($img.Width, $img.Height)
                      $bmp = New-Object System.Drawing.Bitmap 256, 256
                      $gr = [System.Drawing.Graphics]::FromImage($bmp)
                      $gr.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                      $src = New-Object System.Drawing.Rectangle ([int](($img.Width - $side) / 2)), ([int](($img.Height - $side) / 2)), $side, $side
                      $gr.DrawImage($img, (New-Object System.Drawing.Rectangle 0, 0, 256, 256), $src, [System.Drawing.GraphicsUnit]::Pixel)
                      $old = Join-Path $dir "art-$run-$n.png"
                      $n++
                      $file = Join-Path $dir "art-$run-$n.png"
                      $bmp.Save($file, [System.Drawing.Imaging.ImageFormat]::Png)
                      $gr.Dispose(); $bmp.Dispose(); $img.Dispose(); $st.Dispose()
                      Remove-Item $old -Force
                      $art = $file
                    } catch { $art = '' }
                  }
                  $vol = if ($null -ne $script:base) { $script:base } else { [GoopVolume]::Get($script:id) }
                  $o = [ordered]@{
                    ok = 1; title = $p.Title; artist = $p.Artist; album = $p.AlbumTitle
                    app = $script:id; status = [int]$pb.PlaybackStatus
                    pos = [long]$tl.Position.TotalMilliseconds; end = [long]$tl.EndTime.TotalMilliseconds
                    upd = [long]$tl.LastUpdatedTime.ToUnixTimeMilliseconds(); art = $art
                    seek = [int]$c.IsPlaybackPositionEnabled; next = [int]$c.IsNextEnabled; prev = [int]$c.IsPreviousEnabled
                    shuffle = $(if ($c.IsShuffleEnabled) { [int][bool]$pb.IsShuffleActive } else { -1 })
                    repeat = $(if ($c.IsRepeatEnabled) { [int]$pb.AutoRepeatMode } else { -1 })
                    vol = $(if ($vol -lt 0) { -1 } else { [int][Math]::Round($vol * 100) }); apps = $apps
                  }
                }
              } else { $lastKey = '' }
              [Console]::Out.WriteLine(($o | ConvertTo-Json -Compress))
              [Console]::Out.Flush()
              for ($i = 0; $i -lt 7; $i++) {
                Step-Duck
                # After a command, read again as soon as the app has had a moment to act on it.
                if (Run-Commands) { $i = [Math]::Max($i, 4) }
                Start-Sleep -Milliseconds 50
              }
            }
            """;
}