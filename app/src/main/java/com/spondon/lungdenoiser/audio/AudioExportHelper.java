package com.spondon.lungdenoiser.audio;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Exports WAV recordings to the device's public Downloads/DigitalStethoscope folder.
 */
public final class AudioExportHelper {

    private AudioExportHelper() {}

    public static String saveWavToDownloads(Context ctx, File srcWav, String baseTitle, String suffix) throws IOException {
        if (srcWav == null || !srcWav.exists()) {
            throw new IOException("Audio file not found");
        }
        String cleanTitle = (baseTitle == null ? "recording" : baseTitle)
                .replaceAll("[^a-zA-Z0-9._-]+", "_")
                .replaceAll("^_+|_+$", "");
        if (cleanTitle.isEmpty()) cleanTitle = "recording";
        String fileName = cleanTitle + "_" + suffix + ".wav";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, "audio/wav");
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DigitalStethoscope");
            cv.put(MediaStore.Downloads.IS_PENDING, 1);

            Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) {
                throw new IOException("Could not create file in Downloads");
            }
            try (InputStream in = new FileInputStream(srcWav);
                 OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("Could not open output stream");
                copyStream(in, out);
            }
            cv.clear();
            cv.put(MediaStore.Downloads.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, cv, null, null);
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "DigitalStethoscope");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("Could not create Downloads/DigitalStethoscope folder");
            }
            File dst = new File(dir, fileName);
            try (InputStream in = new FileInputStream(srcWav);
                 OutputStream out = new FileOutputStream(dst)) {
                copyStream(in, out);
            }
        }
        return "Downloads/DigitalStethoscope/" + fileName;
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        out.flush();
    }
}
