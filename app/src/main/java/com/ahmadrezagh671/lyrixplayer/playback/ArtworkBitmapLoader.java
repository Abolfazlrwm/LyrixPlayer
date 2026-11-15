package com.ahmadrezagh671.lyrixplayer.playback;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.util.Size;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.util.BitmapLoader;
import androidx.media3.common.util.UnstableApi;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.Futures;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads the cover art shown in the notification, on the lock screen and in Bluetooth / car displays.
 * <p>
 * Media3's default loader reads the cover address like a plain file, which cannot work for the
 * song address on Android 10+. Here the cover is asked from MediaStore instead
 * ({@link android.content.ContentResolver#loadThumbnail}); any other address is opened normally.
 */
@OptIn(markerClass = UnstableApi.class)
final class ArtworkBitmapLoader implements BitmapLoader {

    private static final int ART_SIZE_PX = 512;

    private final Context context;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    ArtworkBitmapLoader(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public boolean supportsMimeType(@NonNull String mimeType) {
        return mimeType.startsWith("image/");
    }

    @NonNull
    @Override
    public ListenableFuture<Bitmap> decodeBitmap(@NonNull byte[] data) {
        return Futures.submit(() -> {
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (bitmap == null) {
                throw new IOException("Could not decode the picture");
            }
            return bitmap;
        }, executor);
    }

    @NonNull
    @Override
    public ListenableFuture<Bitmap> loadBitmap(@NonNull Uri uri) {
        return Futures.submit(() -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isSongUri(uri)) {
                return context.getContentResolver()
                        .loadThumbnail(uri, new Size(ART_SIZE_PX, ART_SIZE_PX), null);
            }
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                Bitmap bitmap = in == null ? null : BitmapFactory.decodeStream(in);
                if (bitmap == null) {
                    throw new IOException("Could not read the picture");
                }
                return bitmap;
            }
        }, executor);
    }

    private static boolean isSongUri(Uri uri) {
        String path = uri.getPath();
        return "content".equals(uri.getScheme()) && "media".equals(uri.getAuthority())
                && path != null && path.startsWith("/external/audio/media/");
    }
}
