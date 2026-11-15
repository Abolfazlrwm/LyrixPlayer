package com.ahmadrezagh671.lyrixplayer.lyrics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/** Lets {@link EmbeddedLyricsReader} read from a FileChannel (e.g. a ParcelFileDescriptor). */
final class ChannelByteSource implements EmbeddedLyricsReader.ByteSource {

    private final FileChannel channel;

    ChannelByteSource(FileChannel channel) {
        this.channel = channel;
    }

    @Override
    public long length() throws IOException {
        return channel.size();
    }

    @Override
    public int read(long pos, byte[] dst, int off, int len) throws IOException {
        return channel.read(ByteBuffer.wrap(dst, off, len), pos);
    }
}
