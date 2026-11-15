package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.data.DataFetcher;
import com.bumptech.glide.load.model.ModelLoader;
import com.bumptech.glide.load.model.ModelLoaderFactory;
import com.bumptech.glide.load.model.MultiModelLoaderFactory;
import com.bumptech.glide.signature.ObjectKey;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Cover art for a song, the way Android 10+ wants it.
 * <p>
 * The old "content://media/external/audio/albumart/ID" address is deprecated and does not work
 * reliably any more. Since Android 10 the cover (embedded in the file, or the album's) is asked from
 * MediaStore with {@link ContentResolver#loadThumbnail}, using the song's own address
 * ("content://media/external/audio/media/ID"). Glide cannot do that by itself, so this loader
 * teaches it. On Android 9 and older it steps aside ({@link #handles} is false) and Glide uses the
 * old address as before.
 * <p>
 * The notification and lock screen cover goes through {@link ArtworkBitmapLoader}, which uses the
 * same call.
 */
public final class AudioThumbnailLoader implements ModelLoader<Uri, InputStream> {

    /** Used when Glide doesn't say how big the picture should be. */
    private static final int DEFAULT_SIZE_PX = 512;
    private static final int MAX_SIZE_PX = 1024;

    private final Context context;

    private AudioThumbnailLoader(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** true for "content://media/external/audio/media/ID" (a song, not an album-art address). */
    static boolean isSongUri(@Nullable Uri uri) {
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || !MediaStore.AUTHORITY.equals(uri.getAuthority())) {
            return false;
        }
        String path = uri.getPath();
        return path != null && path.startsWith("/external/audio/media/");
    }

    @Nullable
    @Override
    public LoadData<InputStream> buildLoadData(@NonNull Uri uri, int width, int height,
                                               @NonNull Options options) {
        return new LoadData<>(new ObjectKey(uri), new Fetcher(context, uri, width, height));
    }

    @Override
    public boolean handles(@NonNull Uri uri) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isSongUri(uri);
    }

    private static final class Fetcher implements DataFetcher<InputStream> {

        private final Context context;
        private final Uri uri;
        private final int size;

        Fetcher(Context context, Uri uri, int width, int height) {
            this.context = context;
            this.uri = uri;
            // Glide passes a negative number for "original size"
            int wanted = Math.max(width, height);
            this.size = wanted > 0 ? Math.min(wanted, MAX_SIZE_PX) : DEFAULT_SIZE_PX;
        }

        @Override
        public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super InputStream> callback) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                callback.onLoadFailed(new IOException("Needs Android 10 or newer"));
                return;
            }
            try {
                Bitmap bitmap = context.getContentResolver()
                        .loadThumbnail(uri, new Size(size, size), null);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
                callback.onDataReady(new ByteArrayInputStream(out.toByteArray()));
            } catch (IOException | RuntimeException e) {
                // no cover art for this song: Glide shows the placeholder
                callback.onLoadFailed(e);
            }
        }

        @Override
        public void cleanup() {
            // nothing to close: the data is an in-memory stream
        }

        @Override
        public void cancel() {
            // the call is short, nothing to cancel
        }

        @NonNull
        @Override
        public Class<InputStream> getDataClass() {
            return InputStream.class;
        }

        @NonNull
        @Override
        public DataSource getDataSource() {
            return DataSource.LOCAL;
        }
    }

    public static final class Factory implements ModelLoaderFactory<Uri, InputStream> {

        private final Context context;

        public Factory(@NonNull Context context) {
            this.context = context.getApplicationContext();
        }

        @NonNull
        @Override
        public ModelLoader<Uri, InputStream> build(@NonNull MultiModelLoaderFactory factory) {
            return new AudioThumbnailLoader(context);
        }

        @Override
        public void teardown() {
            // nothing to release
        }
    }
}
