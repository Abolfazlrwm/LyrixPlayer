package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.ahmadrezagh671.lyrixplayer.settings.SettingsManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds lyrics for a song. Order:
 * <ol>
 *   <li>memory</li>
 *   <li>cache on disk (this is also where imported .lrc files live)</li>
 *   <li>the providers, in the order the user chose in Settings (default: the song file's own tags,
 *       LRCLIB, lyrics.ovh). The first provider that has lyrics wins.</li>
 * </ol>
 * Whatever is found online is saved together with its source, so each song is downloaded once.
 * <p>
 * The disk cache is keyed by the MediaStore id, which Android can hand out again after a re-scan.
 * So every stored lyrics file also remembers which song it was for (title + length); if the song
 * behind an id no longer matches, the stored lyrics are thrown away instead of being shown for the
 * wrong song.
 * <p>
 * Call from the main thread; callbacks come back on the main thread.
 */
public final class LyricsRepository {

    public interface Callback {
        /**
         * @param lyrics       null when nothing was found. {@link Lyrics#source} says where it came from.
         * @param networkError true if nothing was found AND every provider failed (offline...)
         */
        void onResult(@Nullable Lyrics lyrics, boolean networkError);
    }

    /** How many songs' lyrics are kept parsed in memory (the disk cache has the rest). */
    private static final int MEMORY_ENTRIES = 30;
    /** Two files of the same song can differ a little in length; more than this = another song. */
    private static final long DURATION_TOLERANCE_MS = 2000;

    public interface SizeCallback {
        void onResult(long bytes);
    }

    /** Lyrics in memory, together with the song they were stored for. */
    private static final class CacheEntry {
        final Lyrics lyrics;
        final String fingerprint;

        CacheEntry(Lyrics lyrics, String fingerprint) {
            this.lyrics = lyrics;
            this.fingerprint = fingerprint;
        }
    }

    /** Biggest lyrics file we accept. A real .lrc is a few KB; this stops a wrong pick (a video...) from filling the memory. */
    private static final int MAX_IMPORT_BYTES = 2 * 1024 * 1024;

    private static LyricsRepository instance;

    public static synchronized LyricsRepository get(@NonNull Context context) {
        if (instance == null) {
            instance = new LyricsRepository(context.getApplicationContext());
        }
        return instance;
    }

    private final Context appContext;
    private final File cacheDir;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    /** Most recently used songs only: a long listening session must not fill the memory. */
    private final LruCache<String, CacheEntry> memory = new LruCache<>(MEMORY_ENTRIES);

    /**
     * All known providers by id. To add another source: implement LyricsProvider, put it here and
     * add its id to LyricsSource.ORDERABLE.
     */
    private final Map<String, LyricsProvider> providers = new HashMap<>();

    private LyricsRepository(Context appContext) {
        this.appContext = appContext;
        this.cacheDir = new File(appContext.getFilesDir(), "lyrics");
        HttpUtils.init(appContext);

        for (LyricsProvider provider : new LyricsProvider[]{
                new EmbeddedLyricsProvider(appContext),
                new LrclibProvider(), new LyricsOvhProvider()}) {
            providers.put(provider.getId(), provider);
        }
    }

    public void load(@NonNull String mediaId,
                     @NonNull LyricsQuery query,
                     @NonNull Callback callback) {

        CacheEntry cached = memory.get(mediaId);
        if (cached != null) {
            if (matches(cached.fingerprint, cached.lyrics.source, query)) {
                callback.onResult(cached.lyrics, false);
                return;
            }
            memory.remove(mediaId); // the id belongs to another song now
        }

        executor.execute(() -> {
            // 1. disk
            Lyrics result = readCache(mediaId, query);
            boolean networkError = false;

            // 2. providers, in the user's order
            if (result == null) {
                HttpUtils.setWeakNetworkMode(SettingsManager.get(appContext).isWeakNetworkMode());

                List<LyricsProvider> ordered = new ArrayList<>();
                for (String id : SettingsManager.get(appContext).getLyricsSourceOrder()) {
                    LyricsProvider provider = providers.get(id);
                    if (provider != null) {
                        ordered.add(provider);
                    }
                }

                int onlineTotal = 0;
                int onlineFailures = 0;
                for (LyricsProvider provider : ordered) {
                    boolean online = !LyricsSource.EMBEDDED.equals(provider.getId());
                    if (online) {
                        onlineTotal++;
                    }
                    try {
                        String raw = provider.fetch(query);
                        Lyrics parsed = LrcParser.parse(raw);
                        if (parsed != null) {
                            result = parsed.withSource(provider.getId());
                            writeCache(mediaId, raw, provider.getId(), query);
                            break;
                        }
                    } catch (Exception e) {
                        if (online) {
                            onlineFailures++;
                        }
                    }
                }

                // "can't reach the service" only if every online source failed (reading the file
                // failing doesn't say anything about the network)
                if (result == null) {
                    networkError = onlineTotal > 0 && onlineFailures == onlineTotal;
                }
            }

            finish(mediaId, query, result, networkError, callback);
        });
    }

    /**
     * Asks ONE specific source (the user picked it for this song). If it has lyrics they replace
     * whatever was stored for the song; if not, nothing changes.
     */
    public void loadFromSource(@NonNull String mediaId,
                               @NonNull String sourceId,
                               @NonNull LyricsQuery query,
                               @NonNull Callback callback) {
        LyricsProvider provider = providers.get(sourceId);
        if (provider == null) {
            callback.onResult(null, false);
            return;
        }

        executor.execute(() -> {
            Lyrics result = null;
            boolean networkError = false;
            // same timeouts as the automatic search (load() sets this too)
            HttpUtils.setWeakNetworkMode(SettingsManager.get(appContext).isWeakNetworkMode());
            try {
                String raw = provider.fetch(query);
                Lyrics parsed = LrcParser.parse(raw);
                if (parsed != null) {
                    result = parsed.withSource(sourceId);
                    writeCache(mediaId, raw, sourceId, query); // replaces what was stored for this song
                }
            } catch (Exception e) {
                // Reading the song's own tags failing says nothing about the network
                networkError = !LyricsSource.EMBEDDED.equals(sourceId);
            }
            finish(mediaId, query, result, networkError, callback);
        });
    }

    /** Forgets the stored lyrics of a song, so the next load searches again using the source order. */
    public void forget(@NonNull String mediaId) {
        memory.remove(mediaId);
        deleteFiles(mediaId);
    }

    /** Reads a .lrc / .txt file the user picked and stores it as this song's lyrics. */
    public void importFile(@NonNull String mediaId, @NonNull LyricsQuery query, @NonNull Uri uri,
                           @NonNull Callback callback) {
        executor.execute(() -> {
            Lyrics result = null;
            try {
                ContentResolver resolver = appContext.getContentResolver();
                try (InputStream in = resolver.openInputStream(uri)) {
                    if (in != null) {
                        String raw = new String(readLimited(in, MAX_IMPORT_BYTES), StandardCharsets.UTF_8);
                        Lyrics parsed = LrcParser.parse(raw);
                        if (parsed != null) {
                            result = parsed.withSource(LyricsSource.LOCAL);
                            writeCache(mediaId, raw, LyricsSource.LOCAL, query);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            finish(mediaId, query, result, false, callback);
        });
    }

    // Cache management (Settings): only DOWNLOADED lyrics count as cache. Lyrics the user imported
    // from a file are theirs and are kept.

    /** How many bytes the downloaded lyrics take on disk. Callback on the main thread. */
    public void getCacheSize(@NonNull SizeCallback callback) {
        executor.execute(() -> {
            long total = 0;
            for (String id : downloadedIds()) {
                total += fileSize(lyricsFile(id)) + fileSize(sourceFile(id)) + fileSize(fingerprintFile(id));
            }
            long size = total;
            mainHandler.post(() -> callback.onResult(size));
        });
    }

    /** Deletes the downloaded lyrics (imported ones stay). The answer is how many bytes were freed. */
    public void clearDownloaded(@NonNull SizeCallback callback) {
        executor.execute(() -> {
            long freed = 0;
            for (String id : downloadedIds()) {
                freed += fileSize(lyricsFile(id)) + fileSize(sourceFile(id)) + fileSize(fingerprintFile(id));
                deleteFiles(id);
            }
            long result = freed;
            mainHandler.post(() -> {
                memory.evictAll(); // imported lyrics are simply read from disk again
                callback.onResult(result);
            });
        });
    }

    /** Ids (file names) of the stored lyrics whose source is not "imported by the user". */
    private List<String> downloadedIds() {
        List<String> ids = new ArrayList<>();
        File[] files = cacheDir.listFiles();
        if (files == null) {
            return ids;
        }
        for (File file : files) {
            String name = file.getName();
            if (!name.endsWith(".lrc")) {
                continue;
            }
            String id = name.substring(0, name.length() - ".lrc".length());
            String source = readText(new File(cacheDir, id + ".src"));
            if (source != null && !source.trim().isEmpty() && !LyricsSource.LOCAL.equals(source.trim())) {
                ids.add(id);
            }
        }
        return ids;
    }

    private static long fileSize(File file) {
        return file.exists() ? file.length() : 0;
    }

    /** Reads the whole stream, but gives up (IOException) once it is bigger than {@code maxBytes}. */
    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("File is too big to be a lyrics file");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private void finish(String mediaId, LyricsQuery query, Lyrics result, boolean networkError,
                        Callback callback) {
        mainHandler.post(() -> {
            if (result != null) {
                // replaces older lyrics after an import
                memory.put(mediaId, new CacheEntry(result, fingerprint(query)));
            }
            callback.onResult(result, networkError);
        });
    }

    // Disk cache: <id>.lrc holds the text, <id>.src the source id, <id>.fp which song it was for
    private File lyricsFile(String mediaId) {
        return new File(cacheDir, safeName(mediaId) + ".lrc");
    }

    private File sourceFile(String mediaId) {
        return new File(cacheDir, safeName(mediaId) + ".src");
    }

    private File fingerprintFile(String mediaId) {
        return new File(cacheDir, safeName(mediaId) + ".fp");
    }

    private static String safeName(String mediaId) {
        return mediaId.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private void deleteFiles(String mediaId) {
        lyricsFile(mediaId).delete();
        sourceFile(mediaId).delete();
        fingerprintFile(mediaId).delete();
    }

    /** Which song these lyrics belong to: "title\nlengthMs". */
    private static String fingerprint(LyricsQuery query) {
        return query.title.trim().toLowerCase(Locale.ROOT) + "\n" + query.durationMs;
    }

    /**
     * Do lyrics stored with this fingerprint still belong to the song in {@code query}?
     * No stored fingerprint (cache from an older version) = assume yes. Lyrics imported by the
     * user ignore the title, so editing a song's tags doesn't lose them; the length must still fit.
     */
    private static boolean matches(@Nullable String stored, @Nullable String source, LyricsQuery query) {
        if (stored == null || stored.isEmpty()) {
            return true;
        }
        int newline = stored.lastIndexOf('\n');
        if (newline < 0) {
            return true;
        }
        String storedTitle = stored.substring(0, newline);
        long storedDuration;
        try {
            storedDuration = Long.parseLong(stored.substring(newline + 1).trim());
        } catch (NumberFormatException e) {
            return true;
        }

        if (storedDuration > 0 && query.durationMs > 0
                && Math.abs(storedDuration - query.durationMs) > DURATION_TOLERANCE_MS) {
            return false;
        }
        boolean imported = source == null || LyricsSource.LOCAL.equals(source);
        return imported || storedTitle.equals(query.title.trim().toLowerCase(Locale.ROOT));
    }

    @Nullable
    private Lyrics readCache(String mediaId, LyricsQuery query) {
        String raw = readText(lyricsFile(mediaId));
        Lyrics parsed = LrcParser.parse(raw);
        if (parsed == null) {
            return null;
        }
        String source = readText(sourceFile(mediaId));
        // no .src file = stored without a known origin, treat as local
        String sourceId = source == null || source.trim().isEmpty() ? LyricsSource.LOCAL : source.trim();

        String stored = readText(fingerprintFile(mediaId));
        if (!matches(stored, sourceId, query)) {
            deleteFiles(mediaId); // the id was reused by another song: these are the wrong lyrics
            return null;
        }
        if (stored == null) {
            writeText(fingerprintFile(mediaId), fingerprint(query)); // older cache: remember the song now
        }
        return parsed.withSource(sourceId);
    }

    @Nullable
    private static String readText(File file) {
        if (!file.exists()) {
            return null;
        }
        try (InputStream in = new FileInputStream(file)) {
            return new String(HttpUtils.readAll(in), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeCache(String mediaId, String raw, String source, LyricsQuery query) {
        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return;
        }
        // not fatal if it fails: lyrics still show this session
        writeText(lyricsFile(mediaId), raw);
        writeText(sourceFile(mediaId), source);
        writeText(fingerprintFile(mediaId), fingerprint(query));
    }

    private static void writeText(File file, String text) {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }
}
