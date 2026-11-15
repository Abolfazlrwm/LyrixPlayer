package com.ahmadrezagh671.lyrixplayer.utilities;

import android.Manifest;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Deletes songs' files from the phone. Android does not let an app delete audio files freely, so
 * what happens depends on the version:
 * <ul>
 *   <li>Android 11+: the system asks the user to allow it (one question for a whole batch), and
 *       deletes the files itself.</li>
 *   <li>Android 10: every file fails first with a "recoverable" error; after the user allows
 *       access to it, the delete is tried again. So many songs = many questions, Android's rule.</li>
 *   <li>Android 9 and older: needs the storage permission, which is asked once.</li>
 * </ul>
 * Create it in {@code onCreate()} (it registers for results, which must happen before the screen starts).
 * <p>
 * The system dialog can outlive the activity (screen rotation, process death), so call
 * {@link #saveState} from {@code onSaveInstanceState} and {@link #restoreState} right after creating it.
 */
public final class SongDeleter {

    public interface Listener {
        /** These files are gone (everything that was deleted, also when only part of the job worked). */
        void onDeleted(@NonNull List<Long> songIds);

        /** Android refused to delete this many songs. Saying "no" in a system dialog is not reported. */
        void onFailed(int count);
    }

    /** Android 11+: the most songs in one system question (a bigger request can be too large for Android). */
    private static final int BATCH_SIZE = 300;

    private static final String STATE_REMAINING = "song_deleter_remaining";
    private static final String STATE_DELETED = "song_deleter_deleted";
    private static final String STATE_FAILED = "song_deleter_failed";
    private static final String STATE_RETRY = "song_deleter_retry";
    private static final String STATE_BATCH = "song_deleter_batch";

    private final ComponentActivity activity;
    private final Listener listener;
    private final ActivityResultLauncher<IntentSenderRequest> allowLauncher;
    private final ActivityResultLauncher<String> storagePermissionLauncher;

    /** Still to do. While a question is open, the first one(s) are what it is about. */
    private final List<Long> remaining = new ArrayList<>();
    private final List<Long> deleted = new ArrayList<>();
    private int failed;
    /** Android 10: after the user allowed access, the delete still has to be repeated. */
    private boolean retryAfterAllow;
    /** Android 11+: how many of {@link #remaining} the open question is about. */
    private int batchSize;

    public SongDeleter(@NonNull ComponentActivity activity, @NonNull Listener listener) {
        this.activity = activity;
        this.listener = listener;

        allowLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(),
                result -> {
                    if (remaining.isEmpty()) {
                        return; // nothing was waiting (state lost)
                    }
                    boolean allowed = result.getResultCode() == android.app.Activity.RESULT_OK;
                    if (!allowed) {
                        finish(); // the user said no: stop here, report what was already deleted
                    } else if (retryAfterAllow) {
                        retryAfterAllow = false;
                        processNext(); // Android 10: now the same file can be deleted
                    } else {
                        // Android 11+: the system already deleted this batch
                        for (int i = 0; i < batchSize && !remaining.isEmpty(); i++) {
                            deleted.add(remaining.remove(0));
                        }
                        requestNextBatch();
                    }
                }
        );
        storagePermissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (remaining.isEmpty()) {
                        return;
                    }
                    if (granted) {
                        processNext();
                    } else {
                        finish(); // the user said no
                    }
                }
        );
    }

    /** Call from {@code onSaveInstanceState}: remembers a delete that is waiting for the system dialog. */
    public void saveState(@NonNull Bundle out) {
        out.putLongArray(STATE_REMAINING, toArray(remaining));
        out.putLongArray(STATE_DELETED, toArray(deleted));
        out.putInt(STATE_FAILED, failed);
        out.putBoolean(STATE_RETRY, retryAfterAllow);
        out.putInt(STATE_BATCH, batchSize);
    }

    /** Call right after creating the deleter, with the Bundle given to {@code onCreate}. */
    public void restoreState(@Nullable Bundle saved) {
        if (saved == null) {
            return;
        }
        remaining.clear();
        deleted.clear();
        addAll(remaining, saved.getLongArray(STATE_REMAINING));
        addAll(deleted, saved.getLongArray(STATE_DELETED));
        failed = saved.getInt(STATE_FAILED, 0);
        retryAfterAllow = saved.getBoolean(STATE_RETRY, false);
        batchSize = saved.getInt(STATE_BATCH, 0);
    }

    /** Call this after the user confirmed in our own dialog. */
    public void delete(long songId) {
        delete(Collections.singletonList(songId));
    }

    /** Call this after the user confirmed in our own dialog. */
    public void delete(@NonNull List<Long> songIds) {
        remaining.clear();
        deleted.clear();
        failed = 0;
        retryAfterAllow = false;
        batchSize = 0;
        remaining.addAll(new LinkedHashSet<>(songIds)); // no song twice
        if (remaining.isEmpty()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestNextBatch();
        } else {
            processNext();
        }
    }

    /** Android 11+: ask the system to delete the next batch (it asks the user, then deletes). */
    private void requestNextBatch() {
        if (remaining.isEmpty()) {
            finish();
            return;
        }
        batchSize = Math.min(BATCH_SIZE, remaining.size());
        List<Uri> uris = new ArrayList<>(batchSize);
        for (int i = 0; i < batchSize; i++) {
            uris.add(uriOf(remaining.get(i)));
        }
        PendingIntent request = MediaStore.createDeleteRequest(activity.getContentResolver(), uris);
        launchAllowRequest(request.getIntentSender());
    }

    /** Android 10 and older: delete one by one, and react if Android wants something first. */
    private void processNext() {
        ContentResolver resolver = activity.getContentResolver();
        while (!remaining.isEmpty()) {
            long songId = remaining.get(0);
            try {
                int rows = resolver.delete(uriOf(songId), null, null);
                remaining.remove(0);
                if (rows > 0) {
                    deleted.add(songId);
                } else {
                    failed++;
                }
            } catch (SecurityException e) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e instanceof RecoverableSecurityException) {
                    retryAfterAllow = true; // the same song is tried again after the answer
                    launchAllowRequest(((RecoverableSecurityException) e).getUserAction()
                            .getActionIntent().getIntentSender());
                    return;
                } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasStoragePermission()) {
                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                    return;
                }
                remaining.remove(0);
                failed++;
            }
        }
        finish();
    }

    private void launchAllowRequest(IntentSender sender) {
        allowLauncher.launch(new IntentSenderRequest.Builder(sender).build());
    }

    private boolean hasStoragePermission() {
        return ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Ends the job (also when the user stopped it) and tells what happened. */
    private void finish() {
        List<Long> done = new ArrayList<>(deleted);
        int notDone = failed;
        remaining.clear();
        deleted.clear();
        failed = 0;
        retryAfterAllow = false;
        batchSize = 0;
        if (!done.isEmpty()) {
            listener.onDeleted(done);
        }
        if (notDone > 0) {
            listener.onFailed(notDone);
        }
    }

    private static long[] toArray(List<Long> list) {
        long[] result = new long[list.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = list.get(i);
        }
        return result;
    }

    private static void addAll(List<Long> list, @Nullable long[] values) {
        if (values == null) {
            return;
        }
        for (long value : values) {
            list.add(value);
        }
    }

    private static Uri uriOf(long songId) {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId);
    }
}
