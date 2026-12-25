package co.goop.mediaplayer;

import co.goop.mediaplayer.ui.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Keeps the mod up to date from its GitHub releases.
 *
 * Windows will not let a jar be replaced while the game has it open, so the new one is put beside
 * the old: Fabric runs the newer of two versions of a mod, and that one clears the old away when it
 * starts. Nothing changes in the middle of a game: when a new version turns up while playing, it is
 * fetched and the player is told to restart.
 */
public final class Updater {
    private Updater() { }

    private static final String ID = "mediaplayer";
    private static final int MOST = 20 << 20;

    /** How often to look while the game runs. GitHub allows sixty looks an hour from one address. */
    private static final long EVERY = 10 * 60_000;

    private static boolean on = true;
    private static long nextCheck;
    private static volatile boolean busy;
    /** The version waiting for a restart, once there is one. */
    private static volatile String ready = "";
    private static volatile boolean tell;
    private static volatile String trouble = "";

    /** A newer version: its number, its file's name, where that is, and the SHA-256 GitHub gives for it. */
    record Release(String version, String file, String url, String sha256) { }

    public static List<Setting> settings() {
        return List.of(
                new Setting.Section("Updates"),
                new Setting.Toggle("Update automatically", "Looks on GitHub for a new version when the game starts and every ten minutes while you play, and tells you when to restart for it.",
                        () -> on, v -> on = v),
                new Setting.Action("Check for updates", "Look for a new version now.", "Check", () -> check(true)));
    }

    /** Called once the settings are read. */
    static void start() {
        ModContainer mod = FabricLoader.getInstance().getModContainer(ID).orElseThrow();
        Path jar = jar(mod);
        if (jar != null) clearOlder(jar, mod.getMetadata().getVersion());
    }

    /** Looks now and then, and says so once for each new version, when there is someone to see it. */
    static void tick(Minecraft mc) {
        long t = System.currentTimeMillis();
        if (on && t >= nextCheck) {
            nextCheck = t + EVERY;
            check(false);
        }
        if (!tell || mc.player == null) return;
        tell = false;
        SystemToast.add(mc.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                Component.literal("MP6 " + ready + " is ready"), Component.literal("Restart the game to use it"));
        // The pop-up is gone in seconds and easy to miss in a fight; this stays in the chat. Only this player sees it.
        mc.gui.hud.getChat().addClientSystemMessage(Component.literal("[MP6] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("Version " + ready + " is ready. Restart the game to use it.").withStyle(ChatFormatting.WHITE)));
    }

    private static void check(boolean asked) {
        ModContainer mod = FabricLoader.getInstance().getModContainer(ID).orElseThrow();
        Path jar = jar(mod);
        String repo = repo(mod);
        if (repo.isEmpty() || jar == null) { if (asked) Config.notice("Updates are not set up"); return; }
        if (busy) return;
        busy = true;
        if (asked) Config.notice("Checking\u2026");
        Thread t = new Thread(() -> {
            try {
                // One put there by hand counts as well, and one already fetched is not fetched again.
                Version have = mod.getMetadata().getVersion(), newest = newest(jar.getParent(), have, minecraft());
                Release r = null;
                try {
                    r = update("https://api.github.com/repos/" + repo + "/releases/latest", "https://github.com/" + repo + "/releases/download/",
                            newest, minecraft(), jar.getParent());
                } finally {
                    String found = r != null ? r.version : newest.compareTo(have) > 0 ? plain(newest) : "";
                    if (!found.isEmpty() && !found.equals(ready)) {
                        ready = found;
                        tell = true;
                        System.out.println("[MP6] " + found + " is ready for the next start");
                    }
                }
                trouble = "";
                if (asked) Config.notice(ready.isEmpty() ? "MP6 is up to date" : "Restart for MP6 " + ready);
            } catch (Exception e) {
                // Said once, not every ten minutes while offline.
                if (!trouble.equals(e.toString())) System.err.println("[MP6] could not update: " + (trouble = e.toString()));
                if (asked) Config.notice("Could not check");
            } finally {
                busy = false;
            }
        }, "MP6 updater");
        t.setDaemon(true);
        t.start();
    }

    /** owner/name, from the build. */
    private static String repo(ModContainer mod) {
        CustomValue v = mod.getMetadata().getCustomValue("mp6:repo");
        String s = v == null ? "" : v.getAsString();
        return s.matches("[\\w.-]+/[\\w.-]+") ? s : "";
    }

    private static String minecraft() {
        return FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    /** The file this is running from; null when run from a development folder. */
    private static Path jar(ModContainer mod) {
        try {
            for (Path p : mod.getOrigin().getPaths()) if (Files.isRegularFile(p) && p.toString().endsWith(".jar")) return p;
        } catch (UnsupportedOperationException inside) {
            // Packed inside another mod, which looks after its own updates.
        }
        return null;
    }

    // -- the update itself ---------------------------------------------------------

    /** Puts a newer release for this Minecraft into the mods folder; null when there is none. */
    static Release update(String api, String files, Version have, String minecraft, Path mods) throws Exception {
        try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()) {
            HttpResponse<InputStream> answer = get(http, api);
            // No release yet.
            if (answer.statusCode() == 404) { answer.body().close(); return null; }
            Release r = newer(JsonParser.parseString(new String(read(answer), StandardCharsets.UTF_8)).getAsJsonObject(), files, have, minecraft);
            if (r == null) return null;
            byte[] jar = read(get(http, r.url));
            if (!sha256(jar).equalsIgnoreCase(r.sha256)) throw new IOException("the download does not match its checksum");
            // Not .jar until it is all there and known to be the mod: Fabric loads anything that is.
            Path tmp = mods.resolve(r.file + ".part");
            try {
                Files.write(tmp, jar);
                Version is = version(tmp);
                if (is == null || is.compareTo(have) <= 0) throw new IOException("the download is not a newer MP6");
                Files.move(tmp, mods.resolve(r.file), StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            return r;
        }
    }

    private static HttpResponse<InputStream> get(HttpClient http, String url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).header("User-Agent", "MP6").build(),
                HttpResponse.BodyHandlers.ofInputStream());
    }

    private static byte[] read(HttpResponse<InputStream> r) throws IOException {
        try (InputStream in = r.body()) {
            if (r.statusCode() != 200) throw new IOException("GitHub answered " + r.statusCode());
            byte[] b = in.readNBytes(MOST + 1);
            if (b.length > MOST) throw new IOException("the download is too big");
            return b;
        }
    }

    /** The release's jar for this Minecraft, named mp6-(version)+(minecraft).jar, if it is newer than this one. */
    static Release newer(JsonObject release, String files, Version have, String minecraft) throws VersionParsingException {
        for (JsonElement e : release.getAsJsonArray("assets")) {
            JsonObject a = e.getAsJsonObject();
            String name = a.get("name").getAsString(), url = a.get("browser_download_url").getAsString();
            JsonElement digest = a.get("digest");
            String end = "+" + minecraft + ".jar";
            if (!name.matches("mp6-[\\w.+-]+\\.jar") || !name.endsWith(end) || !url.startsWith(files)) continue;
            if (digest == null || digest.isJsonNull() || !digest.getAsString().startsWith("sha256:")) continue;
            String version = name.substring(4, name.length() - end.length());
            if (Version.parse(version).compareTo(have) > 0) return new Release(version, name, url, digest.getAsString().substring(7));
        }
        return null;
    }

    private static String sha256(byte[] b) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    /** The MP6 version in a jar; null when it is some other mod, or no mod. */
    static Version version(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry e = zip.getEntry("fabric.mod.json");
            if (e == null) return null;
            JsonObject o = JsonParser.parseString(new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            return o.get("id").getAsString().equals(ID) ? Version.parse(o.get("version").getAsString()) : null;
        } catch (IOException | RuntimeException | VersionParsingException bad) {
            return null;
        }
    }

    /** Without the Minecraft version some builds carry after a plus. */
    private static String plain(Version v) { return v.getFriendlyString().split("\\+")[0]; }

    /** The newest MP6 in the mods folder, which is what the next start will run; at least the one running. */
    static Version newest(Path mods, Version running, String minecraft) {
        Version best = running;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path p : all) {
                if (!p.getFileName().toString().toLowerCase(Locale.ROOT).matches("mp6.*\\+" + Pattern.quote(minecraft) + "\\b.*")) continue;
                Version v = version(p);
                if (v != null && v.compareTo(best) > 0) best = v;
            }
        } catch (IOException e) {
            // Then the one running is all there is to go by.
        }
        return best;
    }

    /** Clears away versions this one has replaced. One that is still in use is left for next time. */
    static void clearOlder(Path running, Version have) {
        try (DirectoryStream<Path> all = Files.newDirectoryStream(running.getParent(), "mp6-*.jar")) {
            for (Path p : all) {
                if (Files.isSameFile(p, running)) continue;
                Version v = version(p);
                if (v != null && v.compareTo(have) < 0) Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            System.err.println("[MP6] could not clear away an old version: " + e);
        }
    }
}
