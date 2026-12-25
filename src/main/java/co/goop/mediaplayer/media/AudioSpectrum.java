package co.goop.mediaplayer.media;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How loud each part of the sound coming out of your speakers is, right now: the data
 * behind the visualiser bars.
 *
 * Java has no way to hear the computer's output, so a small helper does it with Windows'
 * own loopback capture (the same thing recording software uses to record "what you hear").
 * It splits the latest sound into {@link #BANDS} frequency bands from deep bass to treble,
 * levels them to the song's own loudness, and prints them about 60 times a second. Nothing is recorded or kept;
 * each slice is measured and thrown away. Like {@link MediaSource}, it quits by itself
 * once the game is gone.
 *
 * It hears everything the speakers play, so the game's own sounds move the bars too.
 */
final class AudioSpectrum {

    private AudioSpectrum() { }

    static final int BANDS = 96;
    /** Lower than any sound. */
    static final float QUIET = -200;
    private static final Path DIR = Path.of(System.getProperty("java.io.tmpdir"), "media-player-mod");

    private static volatile float[] bands = new float[BANDS];
    private static volatile long at;
    private static volatile float loudness = QUIET;
    private static Process process;
    private static long nextStart, startedAt, wait = 1_000;
    /** When the helper last said anything: it always does, even with nothing playing, so silence means it is stuck. */
    private static volatile long heardAt;
    private static volatile String trouble = "", lastEnd = "";
    private static final Path ERRORS = DIR.resolve("spectrum-errors.txt");
    private static final Path LISTEN = DIR.resolve("listen-" + ProcessHandle.current().pid() + ".txt");
    /** The app the helper was last told to listen to; null when it has not been told yet. */
    private static String listening;

    /** The latest band levels, 0 to 1, bass first; all zero when nothing has been heard lately. */
    static float[] bands() {
        return System.currentTimeMillis() - at > 1000 ? new float[BANDS] : bands;
    }

    /** How loud the loudest band really is, in decibels: the bands are levelled to the song, this is not. */
    static float loudness() { return System.currentTimeMillis() - at > 1000 ? QUIET : loudness; }

    /**
     * Which app to listen to, by the name Windows' media controls give it; nothing for everything the
     * computer plays. The helper looks at the file a few times a second.
     */
    static synchronized void listenTo(String app) {
        if (process == null || app.equals(listening)) return;
        try {
            Files.writeString(LISTEN, app, StandardCharsets.UTF_8);
            listening = app;
        } catch (Exception ignored) {
            // Tried again next tick; until then it goes on listening to what it was.
        }
    }

    static synchronized void keep(boolean wanted) {
        if (!MediaSource.WINDOWS) return;
        if (!wanted) { stop(); return; }
        long t = System.currentTimeMillis();
        if (process != null && process.isAlive()) {
            // Starting takes a while, since Windows compiles the helper first.
            if (t < (heardAt >= startedAt ? heardAt + 6_000 : startedAt + 30_000)) return;
            System.err.println("[MP6] visualiser stopped answering, starting it again");
            stop();
        }
        if (t < nextStart) return;
        // One that ends early is started again soon, but one that keeps ending less and less often.
        wait = t - startedAt > 60_000 ? 1_000 : Math.min(15_000, wait * 2);
        nextStart = t + wait;
        startedAt = t;
        start();
    }

    static synchronized void stop() {
        if (process != null) process.destroy();
        process = null;
        nextStart = 0;
        try { Files.deleteIfExists(LISTEN); } catch (Exception ignored) { }
    }

    private static void start() {
        try {
            Files.createDirectories(DIR);
            Path script = DIR.resolve("spectrum.ps1");
            Files.writeString(script, SCRIPT, StandardCharsets.UTF_8);
            ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-File", script.toString());
            Files.deleteIfExists(LISTEN);
            listening = null;
            pb.environment().put("GOOP_LISTEN", LISTEN.toString());
            pb.environment().put("GOOP_PARENT", String.valueOf(ProcessHandle.current().pid()));
            pb.redirectError(ERRORS.toFile());
            Process p = pb.start();
            process = p;
            Thread reader = new Thread(() -> read(p), "Media Player spectrum");
            reader.setDaemon(true);
            reader.start();
        } catch (Exception e) {
            System.err.println("[MP6] visualiser could not start: " + e);
        }
    }

    private static void read(Process p) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (process != p) return;
                heardAt = System.currentTimeMillis();
                if (line.startsWith("I ")) System.out.println("[MP6] visualiser: " + line.substring(2));
                if (line.startsWith("E ") && !line.equals(trouble)) System.err.println("[MP6] visualiser: " + (trouble = line).substring(2));
                if (!line.startsWith("B ")) continue;
                String[] parts = line.substring(2).trim().split(" ");
                if (parts.length != BANDS + 1) continue;
                float[] next = new float[BANDS];
                float loud;
                try {
                    for (int i = 0; i < BANDS; i++) next[i] = Integer.parseInt(parts[i]) / 1000f;
                    loud = Integer.parseInt(parts[BANDS]) / 10f;
                } catch (NumberFormatException bad) {
                    continue;
                }
                bands = next;
                loudness = loud;
                at = System.currentTimeMillis();
            }
        } catch (Exception ignored) {
            // The helper ended; keep() starts another.
        }
        if (process == p) ended(p);
    }

    /** It should run as long as the game does. Whatever ended it is worth a line in the log, once for each reason. */
    private static void ended(Process p) {
        String why = "";
        try {
            why = "exit code " + p.waitFor();
            String said = Files.readString(ERRORS, StandardCharsets.ISO_8859_1).strip().replaceAll("\\s+", " ");
            if (!said.isEmpty()) why += ", " + said.substring(0, Math.min(300, said.length()));
        } catch (Exception ignored) {
            // Then the code is all there is.
        }
        if (!why.equals(lastEnd)) System.err.println("[MP6] visualiser helper ended early, starting it again: " + (lastEnd = why));
    }

    /**
     * The helper: C#, compiled by PowerShell on start, talking to Windows' audio engine
     * (WASAPI) directly. It records what the music app alone is playing, so that game sounds, which are
     * often far louder, do not push the music's bars down to nothing; or, when there is no app to
     * follow or Windows is too old for that, everything the default output plays. Left and right are
     * kept apart; the analysis itself is GoopAnalyser, explained there.
     */
    private static final String SCRIPT = """
            $ErrorActionPreference = 'Stop'
            Add-Type -Language CSharp -TypeDefinition @'
            using System;
            using System.Collections.Generic;
            using System.Diagnostics;
            using System.IO;
            using System.Runtime.InteropServices;
            using System.Text;
            using System.Text.RegularExpressions;
            using System.Threading;

            [Guid("72A22D78-CDE4-431D-B8CC-843A71199B6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown), ComImport]
            public interface IActivateAudioInterfaceAsyncOperation {
              [PreserveSig] int GetActivateResult(out int result, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
            }
            [Guid("41D949AB-9862-444A-80F6-C261334DA5EB"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown), ComImport]
            public interface IActivateAudioInterfaceCompletionHandler {
              void ActivateCompleted(IActivateAudioInterfaceAsyncOperation operation);
            }
            /** Marks the handler as callable from any thread, which Windows insists on. */
            [Guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown), ComImport]
            public interface IAgileObject { }
            [ComVisible(true), ClassInterface(ClassInterfaceType.None)]
            public class GoopActivated : IActivateAudioInterfaceCompletionHandler, IAgileObject {
              public readonly ManualResetEvent Done = new ManualResetEvent(false);
              public void ActivateCompleted(IActivateAudioInterfaceAsyncOperation operation) { Done.Set(); }
            }

            public static class GoopAudio {
              [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumerator { }

              [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IMMDeviceEnumerator {
                [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
                [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
              }

              [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IMMDevice {
                [PreserveSig] int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
                [PreserveSig] int OpenPropertyStore(int access, out IntPtr store);
                [PreserveSig] int GetId(out IntPtr id);
              }

              [Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IAudioClient {
                [PreserveSig] int Initialize(int shareMode, int streamFlags, long bufferDuration, long periodicity, IntPtr format, IntPtr sessionGuid);
                [PreserveSig] int GetBufferSize(out uint size);
                [PreserveSig] int GetStreamLatency(out long latency);
                [PreserveSig] int GetCurrentPadding(out uint padding);
                [PreserveSig] int IsFormatSupported(int shareMode, IntPtr format, out IntPtr closest);
                [PreserveSig] int GetMixFormat(out IntPtr format);
                [PreserveSig] int GetDevicePeriod(out long defaultPeriod, out long minimumPeriod);
                [PreserveSig] int Start();
                [PreserveSig] int Stop();
                [PreserveSig] int Reset();
                [PreserveSig] int SetEventHandle(IntPtr handle);
                [PreserveSig] int GetService(ref Guid iid, [MarshalAs(UnmanagedType.IUnknown)] out object service);
              }

              [Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
              interface IAudioCaptureClient {
                [PreserveSig] int GetBuffer(out IntPtr data, out uint frames, out uint flags, out ulong devicePosition, out ulong qpcPosition);
                [PreserveSig] int ReleaseBuffer(uint frames);
                [PreserveSig] int GetNextPacketSize(out uint frames);
              }

              const int N = GoopAnalyser.N, BANDS = GoopAnalyser.BANDS;

              // Without this Sleep(5) really sleeps about 16 ms and every other reading is late.
              [DllImport("winmm.dll")] static extern int timeBeginPeriod(int ms);

              static void Check(int hr) { if (hr < 0) throw new COMException("audio", hr); }

              /**
               * Whether a process is still there, going by Windows' list alone. Asking the process itself
               * (HasExited) needs a permission that some games refuse, and a refusal is not an ending:
               * taking it for one made this quit half a second after every start.
               */
              static bool Alive(int pid) {
                try { using (Process.GetProcessById(pid)) return true; }
                catch (ArgumentException) { return false; }
                catch (Exception) { return true; }
              }

              // -- the music app -----------------------------------------------------------

              [DllImport("Mmdevapi.dll")] static extern int ActivateAudioInterfaceAsync([MarshalAs(UnmanagedType.LPWStr)] string path, ref Guid iid,
                IntPtr parameters, IActivateAudioInterfaceCompletionHandler handler, out IActivateAudioInterfaceAsyncOperation operation);
              [DllImport("kernel32.dll")] static extern IntPtr CreateToolhelp32Snapshot(uint flags, uint pid);
              [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern bool Process32FirstW(IntPtr snapshot, ref Entry entry);
              [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern bool Process32NextW(IntPtr snapshot, ref Entry entry);
              [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr handle);

              [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
              public struct Entry {
                public uint size, usage, pid; public IntPtr heap; public uint module, threads, parent; public int priority; public uint flags;
                [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)] public string file;
              }

              /** The file the game writes the app's name to, what it says, and the app's main process. */
              static string listenFile = "", app = "";
              static int target;
              /** The process that has been heard, so its silence is really silence; and until when to leave the app alone. */
              static int proven;
              static readonly Stopwatch up = Stopwatch.StartNew();
              static long skipUntil;

              /** Whether a program is the app Windows' media controls call by this id. */
              public static bool Same(string id, string program) {
                id = id.ToLowerInvariant();
                program = program.ToLowerInvariant();
                if (program.EndsWith(".exe")) program = program.Substring(0, program.Length - 4);
                if (program.Length < 3) return false;
                if (id.Contains("zunemusic")) return program == "microsoft.media.player" || program == "music.ui";
                if (program == "firefox" && Regex.IsMatch(id, "^[0-9a-f]{16}$")) return true;
                return id.Contains(program);
              }

              /** The app's first process, the one that started its others: listening to it takes them all in. 0 when it is not there. */
              public static int Find(string id, List<Entry> all) {
                Dictionary<uint, Entry> own = new Dictionary<uint, Entry>();
                foreach (Entry e in all) if (Same(id, e.file)) own[e.pid] = e;
                // The longest name that fits is the closest; of several copies, the one with the most processes.
                Dictionary<uint, int> roots = new Dictionary<uint, int>();
                foreach (Entry e in own.Values) {
                  Entry at = e;
                  for (int i = 0; i < 32 && at.parent != at.pid && own.ContainsKey(at.parent) && own[at.parent].file == e.file; i++) at = own[at.parent];
                  int n;
                  roots.TryGetValue(at.pid, out n);
                  roots[at.pid] = n + 1 + (n == 0 ? e.file.Length * 10000 : 0);
                }
                uint best = 0; int most = 0;
                foreach (KeyValuePair<uint, int> r in roots) if (r.Value > most) { most = r.Value; best = r.Key; }
                return (int)best;
              }

              static List<Entry> Processes() {
                List<Entry> all = new List<Entry>();
                IntPtr snapshot = CreateToolhelp32Snapshot(2, 0);
                if (snapshot == new IntPtr(-1)) return all;
                Entry e = new Entry();
                e.size = (uint)Marshal.SizeOf(typeof(Entry));
                for (bool more = Process32FirstW(snapshot, ref e); more; more = Process32NextW(snapshot, ref e)) all.Add(e);
                CloseHandle(snapshot);
                return all;
              }

              /** Which process to listen to now; 0 for everything. */
              static int Wanted() {
                string was = app;
                try { app = File.Exists(listenFile) ? File.ReadAllText(listenFile).Trim() : ""; } catch (Exception) { }
                if (app != was) skipUntil = 0;
                if (app == "") { target = 0; return 0; }
                if (up.ElapsedMilliseconds < skipUntil) return 0;
                if (target == 0 || !Alive(target) || app != targetApp) { target = Find(app, Processes()); targetApp = app; }
                return target;
              }
              static string targetApp = "";

              /** Windows' own recorder for one program and everything it started (Windows 10 2004 and later). */
              static IAudioClient OpenApp(int pid, ref Guid iid) {
                IntPtr what = Marshal.AllocHGlobal(12), variant = Marshal.AllocHGlobal(24);
                try {
                  Marshal.WriteInt32(what, 0, 1);         // record a program
                  Marshal.WriteInt32(what, 4, pid);
                  Marshal.WriteInt32(what, 8, 0);         // and the ones it started
                  for (int i = 0; i < 24; i++) Marshal.WriteByte(variant, i, 0);
                  Marshal.WriteInt16(variant, 0, 65);     // a block of bytes
                  Marshal.WriteInt32(variant, 8, 12);
                  Marshal.WriteIntPtr(variant, 8 + IntPtr.Size, what);
                  GoopActivated handler = new GoopActivated();
                  IActivateAudioInterfaceAsyncOperation operation;
                  Check(ActivateAudioInterfaceAsync(@"VAD\\Process_Loopback", ref iid, variant, handler, out operation));
                  if (!handler.Done.WaitOne(3000)) throw new TimeoutException();
                  int result; object o;
                  Check(operation.GetActivateResult(out result, out o));
                  Check(result);
                  Release(operation);
                  return (IAudioClient)o;
                } finally { Marshal.FreeHGlobal(what); Marshal.FreeHGlobal(variant); }
              }

              static void Say(string line) { Console.Out.WriteLine(line); Console.Out.Flush(); }

              public static void Run(int parent, string file) {
                listenFile = file ?? "";
                // PowerShell's own thread is a kind that Windows' audio callbacks would have to wait for.
                Thread t = new Thread(delegate() { Loop(parent); });
                t.SetApartmentState(ApartmentState.MTA);
                t.Start();
                t.Join();
              }

              static void Loop(int parent) {
                timeBeginPeriod(1);
                // A busy game would otherwise leave this too little time to keep up.
                try { Process.GetCurrentProcess().PriorityClass = ProcessPriorityClass.AboveNormal; } catch (Exception) { }
                while (true) {
                  // It comes back when there is something else to listen to, and throws when the output went away.
                  int pid = Wanted();
                  try { Capture(parent, pid); }
                  catch (IOException) { Environment.Exit(0); }     // the game is gone: nobody is reading this
                  catch (Exception e) {
                    Say("E " + (pid != 0 ? "music app: " : "") + e.GetType().Name + " 0x" + Marshal.GetHRForException(e).ToString("X8"));
                    // Listening to the app alone did not work: everything will do for now.
                    if (pid != 0) skipUntil = up.ElapsedMilliseconds + 60000;
                    else Thread.Sleep(1000);
                  }
                  if (!Alive(parent)) return;
                }
              }

              /** The id of the output Windows plays through now, or nothing when it has none. */
              static string DefaultId(IMMDeviceEnumerator en) {
                IMMDevice dev;
                if (en.GetDefaultAudioEndpoint(0, 1, out dev) < 0) return "";
                try { return Id(dev); } finally { Marshal.ReleaseComObject(dev); }
              }

              static string Id(IMMDevice dev) {
                IntPtr p;
                if (dev.GetId(out p) < 0) return "";
                try { return Marshal.PtrToStringUni(p); } finally { Marshal.FreeCoTaskMem(p); }
              }

              /** Sound can hold values that are not numbers; one would spoil every reading after it. */
              static float Sane(float v) { return v > -8 && v < 8 ? v : 0; }

              static string said = "";
              static readonly AutoResetEvent signal = new AutoResetEvent(false);

              static void Release(object o) { if (o != null) Marshal.ReleaseComObject(o); }

              static void Capture(int parent, int pid) {
                IMMDeviceEnumerator en = (IMMDeviceEnumerator)(new MMDeviceEnumerator());
                IMMDevice dev = null;
                object o = null, co = null;
                try {
                Guid iidClient = new Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2");
                string id = "";
                IAudioClient client;
                int channels = 2, rate = 48000, bits = 32;
                bool isFloat = true;
                if (pid != 0) {
                  o = client = OpenApp(pid, ref iidClient);
                  // This recorder has no format of its own: it converts to the one asked for.
                  IntPtr fmt = Marshal.AllocHGlobal(18);
                  Marshal.WriteInt16(fmt, 0, 3);
                  Marshal.WriteInt16(fmt, 2, 2);
                  Marshal.WriteInt32(fmt, 4, rate);
                  Marshal.WriteInt32(fmt, 8, rate * 8);
                  Marshal.WriteInt16(fmt, 12, 8);
                  Marshal.WriteInt16(fmt, 14, 32);
                  Marshal.WriteInt16(fmt, 16, 0);
                  int made = client.Initialize(0, unchecked((int)0x88060000), 2000000, 0, fmt, IntPtr.Zero);
                  Marshal.FreeHGlobal(fmt);
                  Check(made);
                  // It only starts with an event to signal, though the loop below looks for itself.
                  Check(client.SetEventHandle(signal.SafeWaitHandle.DangerousGetHandle()));
                } else {
                  Check(en.GetDefaultAudioEndpoint(0, 1, out dev));
                  id = Id(dev);
                  Check(dev.Activate(ref iidClient, 23, IntPtr.Zero, out o));
                  client = (IAudioClient)o;
                  IntPtr fmt;
                  Check(client.GetMixFormat(out fmt));
                  int tag = Marshal.ReadInt16(fmt, 0) & 0xFFFF;
                  channels = Marshal.ReadInt16(fmt, 2);
                  rate = Marshal.ReadInt32(fmt, 4);
                  bits = Marshal.ReadInt16(fmt, 14);
                  isFloat = bits == 32 && (tag == 3 || tag == 0xFFFE);
                  int made = client.Initialize(0, 0x00020000, 10000000, 0, fmt, IntPtr.Zero);
                  Marshal.FreeCoTaskMem(fmt);
                  Check(made);
                }
                Guid iidCapture = new Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317");
                Check(client.GetService(ref iidCapture, out co));
                IAudioCaptureClient capture = (IAudioCaptureClient)co;
                Check(client.Start());
                string now0 = pid != 0 ? "listening to " + app : "listening to everything";
                if (now0 != said) Say("I " + (said = now0));

                float[] left = new float[N], right = new float[N];
                int write = 0;
                GoopAnalyser analyser = new GoopAnalyser(rate);
                float[] samples = new float[0];
                short[] shorts = new short[0];
                Stopwatch clock = Stopwatch.StartNew();
                long lastOut = 0, lastCheck = 0, lastData = 0;
                bool heard = false;
                try {
                  while (true) {
                    uint packet;
                    Check(capture.GetNextPacketSize(out packet));
                    while (packet > 0) {
                      IntPtr data; uint frames, flags; ulong p1, p2;
                      Check(capture.GetBuffer(out data, out frames, out flags, out p1, out p2));
                      int count = (int)frames * channels;
                      bool silent = (flags & 2) != 0 || (!isFloat && bits != 16);
                      if (!silent && isFloat) {
                        if (samples.Length < count) samples = new float[count];
                        Marshal.Copy(data, samples, 0, count);
                      } else if (!silent) {
                        if (shorts.Length < count) shorts = new short[count];
                        Marshal.Copy(data, shorts, 0, count);
                      }
                      for (int f = 0; f < frames; f++) {
                        float l = 0, r = 0;
                        if (!silent) {
                          for (int c = 0; c < channels; c++) {
                            float s = isFloat ? samples[f * channels + c] : shorts[f * channels + c] / 32768f;
                            // Surround: centre and bass go to both sides, the rest alternate.
                            if (channels == 1) { l = s; r = s; }
                            else if (channels > 4 && (c == 2 || c == 3)) { l += s * 0.707f; r += s * 0.707f; }
                            else if ((c & 1) == 0) l += s;
                            else r += s;
                          }
                        }
                        if (l > 0.0001f || l < -0.0001f) heard = true;
                        left[write] = Sane(l); right[write] = Sane(r);
                        write = (write + 1) % N;
                      }
                      Check(capture.ReleaseBuffer(frames));
                      lastData = clock.ElapsedMilliseconds;
                      Check(capture.GetNextPacketSize(out packet));
                    }
                    long now = clock.ElapsedMilliseconds;
                    // Windows sends nothing at all when nothing plays: let the bars fall instead of freezing.
                    if (now - lastData > 300) { Array.Clear(left, 0, N); Array.Clear(right, 0, N); }
                    if (now - lastOut >= 16) {
                      double dt = (now - lastOut) / 1000.0;
                      lastOut = now;
                      Console.Out.WriteLine(analyser.Analyse(left, right, write, Math.Min(dt, 0.2)));
                      Console.Out.Flush();
                    }
                    if (now - lastCheck > 500) {
                      lastCheck = now;
                      if (!Alive(parent)) { Say("E the game has closed"); Environment.Exit(0); }
                      if (Wanted() != pid) return;
                      if (pid != 0) {
                        if (heard) proven = pid;
                        // Never a sound from it: the wrong program, or it plays on another device. Everything will do for now.
                        else if (pid != proven && now > 5000) { skipUntil = up.ElapsedMilliseconds + 30000; return; }
                        continue;
                      }
                      // Switched to headphones, say: the old output stays open but falls silent, without any error.
                      string current = DefaultId(en);
                      if (current != "" && current != id) return;
                    }
                    Thread.Sleep(5);
                  }
                } finally {
                  client.Stop();
                }
                } finally {
                  Release(co); Release(o); Release(dev); Release(en);
                }
              }
            }

            /**
             * Turns the last moments of sound into band levels. Four FFTs, long for the bass
             * where notes sit a few hertz apart, shorter going up where timing matters more;
             * neighbours cross-fade where they meet, so there is no seam. Their windows peak
             * near the newest samples, so the long ones do not lag. Left and right are
             * measured apart and their power added, since mixing them first cancels wide
             * sounds. A band is the energy between its two edges, counting bins it only partly
             * covers in part, so a tone reads the same height wherever it falls. A gentle lift
             * per octave makes up for music having less energy up high. Then an automatic
             * level: the loudest recent moment sets the top, holds a moment, and comes down the faster
             * the further the sound has dropped, so that a quiet part, or music turned low, still fills the bars.
             */
            public class GoopAnalyser {
              public const int N = 8192, BANDS = 96;
              const double RANGE = 42;
              static readonly int[] SIZES = { 8192, 4096, 2048, 1024 };
              static readonly double[] SPLITS = { 180, 720, 2800 };

              class Level {
                public int n; public float[] re, im, win; public double[] cos, sin, power; public double norm;
                public Level(int size) {
                  n = size; re = new float[n]; im = new float[n]; win = new float[n];
                  power = new double[n / 2 + 1]; cos = new double[n / 2]; sin = new double[n / 2];
                  double squares = 0; int peak = n * 3 / 4;
                  for (int i = 0; i < n; i++) {
                    double x = i < peak ? Math.PI * i / peak : Math.PI * (1 + (i - peak) / (double)(n - peak));
                    win[i] = (float)(0.5 - 0.5 * Math.Cos(x)); squares += win[i] * (double)win[i];
                  }
                  for (int i = 0; i < n / 2; i++) { cos[i] = Math.Cos(2 * Math.PI * i / n); sin[i] = -Math.Sin(2 * Math.PI * i / n); }
                  // A full-scale sine's bins add up to a power of 1.
                  norm = 4 / (squares * n);
                }
                public void Run(float[] left, float[] right, int write) {
                  int from = write + N - n;
                  // Left as the real part and right as the imaginary: one FFT does both.
                  for (int i = 0; i < n; i++) { int at = (from + i) % N; re[i] = left[at] * win[i]; im[i] = right[at] * win[i]; }
                  Fft(re, im, cos, sin);
                  for (int k = 0; k <= n / 2; k++) {
                    int m = (n - k) % n;
                    power[k] = ((double)re[k] * re[k] + (double)im[k] * im[k] + (double)re[m] * re[m] + (double)im[m] * im[m]) * 0.25 * norm;
                  }
                }
                /** Energy from lo to hi hertz, never narrower than the two bins a tone needs. */
                public double Energy(double lo, double hi, int rate) {
                  double width = rate / (double)n, a = lo / width, b = hi / width;
                  if (b - a < 2) { double mid = Math.Sqrt(lo * hi) / width; a = mid - 1; b = mid + 1; }
                  a = Math.Max(0.5, a); b = Math.Min(n / 2, b);
                  double sum = 0;
                  for (int k = (int)Math.Round(a); k <= n / 2 && k - 0.5 < b; k++)
                    sum += power[k] * Math.Max(0, Math.Min(b, k + 0.5) - Math.Max(a, k - 0.5));
                  return sum;
                }
              }

              readonly int rate;
              readonly Level[] levels = new Level[SIZES.Length];
              readonly double[] f0 = new double[BANDS], f1 = new double[BANDS], db = new double[BANDS];
              double reference = -30, hold;
              readonly StringBuilder sb = new StringBuilder();

              public GoopAnalyser(int rate) {
                this.rate = rate;
                for (int i = 0; i < SIZES.Length; i++) levels[i] = new Level(SIZES[i]);
                double lo = 32, hi = Math.Min(16000, rate / 2.0 - 100);
                for (int b = 0; b < BANDS; b++) {
                  f0[b] = lo * Math.Pow(hi / lo, b / (double)BANDS);
                  f1[b] = lo * Math.Pow(hi / lo, (b + 1) / (double)BANDS);
                }
              }

              public string Analyse(float[] left, float[] right, int write, double dt) {
                foreach (Level l in levels) l.Run(left, right, write);
                double loudest = -200;
                for (int b = 0; b < BANDS; b++) {
                  double centre = Math.Sqrt(f0[b] * f1[b]);
                  // Which FFT: a whole number is one of them, between two is a mix across the split.
                  double pos = 0;
                  foreach (double s in SPLITS) pos += Math.Max(0, Math.Min(1, Math.Log(centre / s, 2) * 1.5 + 0.5));
                  int i = Math.Min(SIZES.Length - 1, (int)pos);
                  double mix = pos - i;
                  double power = levels[i].Energy(f0[b], f1[b], rate);
                  if (mix > 0) power = power * (1 - mix) + levels[i + 1].Energy(f0[b], f1[b], rate) * mix;
                  db[b] = 10 * Math.Log10(power + 1e-18) + Math.Max(0, 2.2 * Math.Log(centre / 150, 2));
                  if (db[b] > loudest) loudest = db[b];
                }
                if (loudest > reference) { reference += (loudest - reference) * 0.6; hold = 0.6; }
                else if (hold > 0) hold -= dt;
                else reference -= (7 + 1.5 * Math.Max(0, reference - Math.Max(loudest, -86) - 6)) * dt;
                if (reference < -86) reference = -86;
                sb.Length = 0;
                sb.Append("B");
                for (int b = 0; b < BANDS; b++) {
                  double v = Math.Max(0, Math.Min(1, (db[b] - (reference + 2 - RANGE)) / RANGE));
                  sb.Append(' ').Append((int)Math.Round(v * 1000));
                }
                // The real loudness goes last, for the game to hold against the Threshold setting.
                sb.Append(' ').Append((int)Math.Round(Math.Max(-200, loudest) * 10));
                return sb.ToString();
              }

              static void Fft(float[] re, float[] im, double[] cos, double[] sin) {
                int n = re.Length;
                for (int i = 1, j = 0; i < n; i++) {
                  int bit = n >> 1;
                  for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                  j ^= bit;
                  if (i < j) {
                    float t = re[i]; re[i] = re[j]; re[j] = t;
                    t = im[i]; im[i] = im[j]; im[j] = t;
                  }
                }
                for (int len = 2; len <= n; len <<= 1) {
                  int half = len / 2, step = n / len;
                  for (int k = 0; k < half; k++) {
                    float cr = (float)cos[k * step], ci = (float)sin[k * step];
                    for (int a = k; a < n; a += len) {
                      int b = a + half;
                      float xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                      re[b] = re[a] - xr; im[b] = im[a] - xi;
                      re[a] += xr; im[a] += xi;
                    }
                  }
                }
              }
            }
            '@
            [GoopAudio]::Run([int]$env:GOOP_PARENT, $env:GOOP_LISTEN)
            """;
}
