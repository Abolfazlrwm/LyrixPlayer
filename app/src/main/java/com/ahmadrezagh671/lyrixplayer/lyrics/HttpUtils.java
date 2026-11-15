package com.ahmadrezagh671.lyrixplayer.lyrics;

import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

final class HttpUtils {

    static final int NORMAL_TIMEOUT_MS = 6000;
    /** Used when "weak network mode" is on. */
    static final int WEAK_NETWORK_TIMEOUT_MS = 18000;

    private static final String REPO_URL = "https://github.com/ahmadrezagh671/lyrixplayer";

    private static volatile int timeoutMs = NORMAL_TIMEOUT_MS;
    private static volatile String userAgent = "LyrixPlayer (Android) (" + REPO_URL + ")";

    /**
     * Builds the User-Agent from the installed app version (versionName in build.gradle.kts), so it
     * never has to be edited by hand. LRCLIB asks clients to identify themselves this way.
     */
    static void init(Context context) {
        String version = "unknown";
        try {
            Context app = context.getApplicationContext();
            String name = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) {
                version = name;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        userAgent = "LyrixPlayer/" + version + " (Android) (" + REPO_URL + ")";
    }

    static void setWeakNetworkMode(boolean enabled) {
        timeoutMs = enabled ? WEAK_NETWORK_TIMEOUT_MS : NORMAL_TIMEOUT_MS;
    }

    private HttpUtils() {
    }

    /** @return the body, or null on 404. Throws on network problems and other HTTP errors. */
    @Nullable
    static String get(String url, @Nullable Map<String, String> headers) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            int timeout = timeoutMs;
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.setRequestProperty("User-Agent", userAgent);
            if (headers != null) {
                for (Map.Entry<String, String> header : headers.entrySet()) {
                    connection.setRequestProperty(header.getKey(), header.getValue());
                }
            }

            int code = connection.getResponseCode();
            if (code == 404) {
                return null;
            }
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = connection.getInputStream()) {
                return new String(readAll(in), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    static String encode(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
