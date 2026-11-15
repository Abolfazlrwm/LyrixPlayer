package com.ahmadrezagh671.lyrixplayer.utilities;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.ahmadrezagh671.lyrixplayer.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class PermissionUtils {

    private PermissionUtils() {
    }

    public static String getAudioPermission() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return Manifest.permission.READ_MEDIA_AUDIO;
        }

        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    public static boolean hasAudioPermission(@NonNull Context context) {

        return ContextCompat.checkSelfPermission(
                context,
                getAudioPermission()
        ) == PackageManager.PERMISSION_GRANTED;
    }

    public static void onAudioPermissionDenied(@NonNull Fragment fragment) {

        Context context = fragment.getContext();

        if (context == null) {
            return;
        }

        Toast.makeText(
                context,
                R.string.permission_audio_denied,
                Toast.LENGTH_LONG
        ).show();

        if (!fragment.shouldShowRequestPermissionRationale(getAudioPermission())) {
            showOpenSettingsDialog(fragment);
        }
    }

    private static void showOpenSettingsDialog(@NonNull Fragment fragment) {

        if (fragment.getContext() == null) {
            return;
        }

        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.permission_audio_settings_title)
                .setMessage(R.string.permission_audio_settings_message)
                .setPositiveButton(R.string.permission_open_settings, (dialog, which) ->
                        fragment.startActivity(new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", fragment.requireContext().getPackageName(), null)
                        )))
                .setNegativeButton(R.string.permission_cancel, null)
                .show();
    }
}