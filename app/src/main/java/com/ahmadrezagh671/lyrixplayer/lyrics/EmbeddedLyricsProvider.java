package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.content.Context;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.FileInputStream;
import java.io.IOException;

/** Lyrics stored inside the song file itself (ID3 / Vorbis / MP4 tags). Works offline. */
public class EmbeddedLyricsProvider implements LyricsProvider {

    private final Context appContext;

    public EmbeddedLyricsProvider(@NonNull Context appContext) {
        this.appContext = appContext;
    }

    @NonNull
    @Override
    public String getId() {
        return LyricsSource.EMBEDDED;
    }

    @Nullable
    @Override
    public String fetch(@NonNull LyricsQuery query) throws IOException {
        if (query.uri == null) {
            return null;
        }
        try (ParcelFileDescriptor pfd = appContext.getContentResolver().openFileDescriptor(query.uri, "r")) {
            if (pfd == null) {
                return null;
            }
            try (FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
                return EmbeddedLyricsReader.read(new ChannelByteSource(in.getChannel()));
            }
        } catch (SecurityException e) {
            throw new IOException("No permission to read the file", e);
        }
    }
}
