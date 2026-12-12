package com.minaflix.updatable;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Durable, app-private copies of personal video documents chosen with ACTION_OPEN_DOCUMENT. */
public final class OfflineFiles {
    private static final Pattern ID = Pattern.compile("[0-9]{6,11}");
    private static final String SUFFIX = ".video";
    private static final long RESERVE = 16L * 1024 * 1024;
    private static final int BLOCK = 128 * 1024;
    private static String writing;

    public interface Progress {
        /** Worker-thread callback. A negative total means unknown size. Return false to cancel. */
        boolean onBytes(long done, long total);
    }
    interface Validator { void check(File staged) throws IOException; }

    private OfflineFiles() { }

    private static File folder(Context c) {
        return new File(c.getFilesDir(), "offline-videos");
    }

    public static File file(Context c, String id) {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("Invalid title ID");
        return new File(folder(c), id + SUFFIX);
    }

    private static boolean complete(File f) {
        return !Files.isSymbolicLink(f.getParentFile().toPath()) && f.isFile()
                && !Files.isSymbolicLink(f.toPath()) && f.length() > 0;
    }

    public static boolean has(Context c, String id) {
        return id != null && ID.matcher(id).matches() && complete(file(c, id));
    }

    /** Every committed copy remains discoverable, even when its title was removed from a list. */
    public static List<String> ids(Context c) {
        List<String> result = new ArrayList<>();
        File dir = folder(c);
        if (!dir.isDirectory() || Files.isSymbolicLink(dir.toPath())) return result;
        synchronized (OfflineFiles.class) {
            if (writing == null) cleanStages(dir);
        }
        File[] saved = dir.listFiles((parent, name) -> name.endsWith(SUFFIX));
        if (saved == null) return result;
        Arrays.sort(saved, Comparator.comparingLong(File::lastModified).reversed().thenComparing(File::getName));
        for (File f : saved) {
            String name = f.getName();
            String id = name.substring(0, name.length() - SUFFIX.length());
            if (ID.matcher(id).matches() && complete(f)) result.add(id);
        }
        return result;
    }

    /** A worker killed by the OS may leave a large incomplete file. */
    private static void cleanStages(File dir) {
        File[] leftovers = dir.listFiles((d, n) -> n.startsWith("copy-") && n.endsWith(".part"));
        if (leftovers != null) for (File old : leftovers) old.delete();
    }

    public static synchronized boolean remove(Context c, String id) {
        return has(c, id) && !id.equals(writing) && file(c, id).delete();
    }

    private static long size(ContentResolver resolver, Uri uri) {
        try (Cursor cur = resolver.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int col = cur.getColumnIndex(OpenableColumns.SIZE);
                if (col >= 0 && !cur.isNull(col)) {
                    long bytes = cur.getLong(col);
                    if (bytes >= 0) return bytes;
                }
            }
        } catch (RuntimeException unavailable) {
            // Some providers expose only a stream. Still enforce the free space budget.
        }
        return -1;
    }

    /** Call on a worker thread, passing only the URI returned by the Android document picker. */
    public static void save(Context c, String id, Uri uri, Progress progress) throws IOException {
        String authority = uri == null ? null : uri.getAuthority();
        if (authority == null || authority.isEmpty() || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())
                || authority.indexOf('@') >= 0 || UpdateFile.AUTHORITY.equalsIgnoreCase(authority)
                || id == null || !ID.matcher(id).matches()) throw new IOException("Choose a video document");
        try {
            ContentResolver resolver = c.getContentResolver();
            long total = size(resolver, uri);
            if (total == 0) throw new IOException("Empty video");
            stage(c, id, resolver.openInputStream(uri), total, progress, OfflineFiles::validateVideo);
        } catch (RuntimeException problem) {
            throw new IOException("Could not read this video", problem);
        }
    }

    private static void report(Progress p, long done, long total) throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted() || (p != null && !p.onBytes(done, total)))
            throw new InterruptedIOException("Import cancelled");
    }

    /** Takes ownership of the stream. No partial or invalid file becomes visible to the player. */
    static void stage(Context c, String id, InputStream source, long total, Progress p,
                      Validator validator) throws IOException {
        if (source == null) throw new IOException("Document unavailable");
        File target = file(c, id);
        File dir = target.getParentFile();
        File pending = null;
        boolean claimed = false;
        try {
            try (InputStream in = source) {
                synchronized (OfflineFiles.class) {
                    if (writing != null) throw new IOException("Another import is active");
                    writing = id;
                    claimed = true;
                }
                report(p, 0, total);
                if ((!dir.isDirectory() && !dir.mkdirs()) || Files.isSymbolicLink(dir.toPath()))
                    throw new IOException("Storage unavailable");
                cleanStages(dir);
                long budget = Math.max(0L, dir.getUsableSpace() - RESERVE);
                if (total > budget || budget == 0) throw new IOException("Not enough space");
                pending = File.createTempFile("copy-", ".part", dir);
                byte[] buffer = new byte[BLOCK];
                long done = 0;
                try (FileOutputStream out = new FileOutputStream(pending)) {
                    for (int n; (n = in.read(buffer)) != -1; ) {
                        if (n == 0 || (total >= 0 && n > total - done))
                            throw new IOException("Invalid document size");
                        if (n > budget - done) throw new IOException("Not enough space");
                        out.write(buffer, 0, n);
                        done += n;
                        report(p, done, total);
                    }
                    if (done == 0 || (total >= 0 && done != total)) throw new IOException("Incomplete video");
                    out.getFD().sync();
                }
            }
            validator.check(pending);
            report(p, pending.length(), total);
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (pending != null) pending.delete();
            if (claimed) synchronized (OfflineFiles.class) { writing = null; }
        }
    }

    private static void validateVideo(File staged) throws IOException {
        // Use file descriptors only. No provider-supplied path or URL is passed to a player.
        try (FileInputStream local = new FileInputStream(staged)) {
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(local.getFD());
                if (extractor.getDrmInitData() != null) throw new IOException("Protected media");
                int video = -1;
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("video/")) { video = i; break; }
                }
                if (video < 0) throw new IOException("Missing video track");
                extractor.selectTrack(video);
                if (extractor.getSampleTrackIndex() != video
                        || (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0)
                    throw new IOException("No playable video sample");
            } finally { extractor.release(); }
        }
        try (FileInputStream local = new FileInputStream(staged)) {
            MediaMetadataRetriever reader = new MediaMetadataRetriever();
            try {
                reader.setDataSource(local.getFD());
                Bitmap frame = Build.VERSION.SDK_INT >= 27
                        ? reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 96, 96)
                        : reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) throw new IOException("Unsupported video format");
                frame.recycle();
            } finally { reader.release(); }
        }
    }
}
