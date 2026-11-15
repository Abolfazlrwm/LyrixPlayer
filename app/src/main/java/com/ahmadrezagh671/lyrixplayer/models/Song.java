package com.ahmadrezagh671.lyrixplayer.models;

import android.net.Uri;

public class Song {

    private final long id;
    private final String title;
    private final String artist;
    private final long duration;
    private final Uri uri;
    private final Uri albumArtUri;

    // Extra tags / file info (used by search and sorting). Empty / 0 when unknown.
    private final String album;
    private final String albumArtist;
    private final String composer;
    private final String genre;
    private final int year;
    /** Track number in the album; MediaStore stores disc * 1000 + track. 0 when unknown. */
    private final int trackNumber;
    private final String fileName;
    private final String path;
    /** Seconds since epoch, as stored by MediaStore. */
    private final long dateAdded;
    private final long dateModified;
    private final long size;
    private final String mimeType;
    /** Bits per second; 0 when unknown (MediaStore only has it on Android 11+). */
    private final int bitrate;

    public Song(long id, String title, String artist, long duration, Uri uri, Uri albumArtUri) {
        this(new Builder(id, uri).title(title).artist(artist).duration(duration).albumArtUri(albumArtUri));
    }

    private Song(Builder b) {
        this.id = b.id;
        this.title = b.title;
        this.artist = b.artist;
        this.duration = b.duration;
        this.uri = b.uri;
        this.albumArtUri = b.albumArtUri;
        this.album = b.album;
        this.albumArtist = b.albumArtist;
        this.composer = b.composer;
        this.genre = b.genre;
        this.year = b.year;
        this.trackNumber = b.trackNumber;
        this.fileName = b.fileName;
        this.path = b.path;
        this.dateAdded = b.dateAdded;
        this.dateModified = b.dateModified;
        this.size = b.size;
        this.mimeType = b.mimeType;
        this.bitrate = b.bitrate;
    }

    public long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getArtist() {
        return artist;
    }

    public long getDuration() {
        return duration;
    }

    public Uri getUri() {
        return uri;
    }

    public Uri getAlbumArtUri() {
        return albumArtUri;
    }

    public String getAlbum() {
        return album;
    }

    public String getAlbumArtist() {
        return albumArtist;
    }

    public String getComposer() {
        return composer;
    }

    public String getGenre() {
        return genre;
    }

    public int getYear() {
        return year;
    }

    public int getTrackNumber() {
        return trackNumber;
    }

    /** Seconds since 1970. */
    public long getDateModified() {
        return dateModified;
    }

    /** File size in bytes. */
    public long getSize() {
        return size;
    }

    public String getMimeType() {
        return mimeType;
    }

    public int getBitrate() {
        return bitrate;
    }

    public String getFileName() {
        return fileName;
    }

    public String getPath() {
        return path;
    }

    public long getDateAdded() {
        return dateAdded;
    }

    public static class Builder {
        private final long id;
        private final Uri uri;
        private Uri albumArtUri;
        private String title = "";
        private String artist = "";
        private long duration;
        private String album = "";
        private String albumArtist = "";
        private String composer = "";
        private String genre = "";
        private int year;
        private int trackNumber;
        private String fileName = "";
        private String path = "";
        private long dateAdded;
        private long dateModified;
        private long size;
        private String mimeType;
        private int bitrate;

        public Builder(long id, Uri uri) {
            this.id = id;
            this.uri = uri;
        }

        public Builder title(String v) { title = v; return this; }
        public Builder artist(String v) { artist = v; return this; }
        public Builder duration(long v) { duration = v; return this; }
        public Builder albumArtUri(Uri v) { albumArtUri = v; return this; }
        public Builder album(String v) { album = orEmpty(v); return this; }
        public Builder albumArtist(String v) { albumArtist = orEmpty(v); return this; }
        public Builder composer(String v) { composer = orEmpty(v); return this; }
        public Builder genre(String v) { genre = orEmpty(v); return this; }
        public Builder year(int v) { year = v; return this; }
        public Builder trackNumber(int v) { trackNumber = v; return this; }
        public Builder fileName(String v) { fileName = orEmpty(v); return this; }
        public Builder path(String v) { path = orEmpty(v); return this; }
        public Builder dateAdded(long v) { dateAdded = v; return this; }
        public Builder dateModified(long v) { dateModified = v; return this; }
        public Builder size(long v) { size = v; return this; }
        public Builder mimeType(String v) { mimeType = v; return this; }
        public Builder bitrate(int v) { bitrate = v; return this; }

        public Song build() {
            return new Song(this);
        }

        private static String orEmpty(String s) {
            return s == null ? "" : s;
        }
    }
}
