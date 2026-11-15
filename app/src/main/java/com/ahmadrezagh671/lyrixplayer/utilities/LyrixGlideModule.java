package com.ahmadrezagh671.lyrixplayer.utilities;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.module.AppGlideModule;

import java.io.InputStream;

/** Registers {@link AudioThumbnailLoader} so every Glide load of a song address finds its cover art. */
@GlideModule
public final class LyrixGlideModule extends AppGlideModule {

    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide, @NonNull Registry registry) {
        // prepend = asked before Glide's own content:// loader, which can't read audio covers
        registry.prepend(Uri.class, InputStream.class, new AudioThumbnailLoader.Factory(context));
    }

    @Override
    public boolean isManifestParsingEnabled() {
        return false; // we have no old-style manifest modules: skips a pointless scan at startup
    }
}
