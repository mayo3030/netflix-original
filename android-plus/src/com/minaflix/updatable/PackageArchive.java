package com.minaflix.updatable;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONObject;

/**
 * User-initiated, read-only backup of the public package files. This class never
 * visits a data directory. The hashes attest to the copied bytes, not the signer.
 */
public final class PackageArchive {
    private static final String PACKAGE = "com.netflix.mediaclient";
    private static final int BLOCK = 128 * 1024;
    private PackageArchive() {}

    private static PackageInfo installed(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(PACKAGE, 0);
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    public static String version(Context context) {
        try {
            PackageInfo p = installed(context);
            return p.versionName != null && !p.versionName.isEmpty()
                    ? p.versionName : Long.toString(code(p));
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return null;
        }
    }

    private static final class Snapshot {
        final long versionCode;
        final String versionName;
        final long updated;
        final File[] files;
        final long[] sizes;
        final long[] modified;

        Snapshot(Context context) throws PackageManager.NameNotFoundException, IOException {
            PackageInfo p = installed(context);
            ApplicationInfo app = p.applicationInfo;
            if (!PACKAGE.equals(p.packageName) || app == null) {
                throw new IOException("Package unavailable");
            }
            versionCode = code(p);
            versionName = p.versionName == null ? "" : p.versionName;
            updated = p.lastUpdateTime;
            String[] splits = app.splitPublicSourceDirs;
            int count = splits == null ? 0 : splits.length;
            if (p.splitNames != null && p.splitNames.length != count) {
                throw new IOException("Incomplete public split list");
            }
            files = new File[count + 1];
            sizes = new long[files.length];
            modified = new long[files.length];
            HashSet<File> seen = new HashSet<>();
            for (int i = 0; i < files.length; i++) {
                String path = i == 0 ? app.publicSourceDir : splits[i - 1];
                if (path == null || !path.endsWith(".apk") || !new File(path).isAbsolute()) {
                    throw new IOException("Public APK unavailable");
                }
                File part = new File(path).getCanonicalFile();
                if (!part.isFile() || !part.canRead() || !seen.add(part)
                        || !part.getName().endsWith(".apk") || part.length() <= 0) {
                    throw new IOException("Public APK unreadable");
                }
                files[i] = part;
                sizes[i] = part.length();
                modified[i] = part.lastModified();
            }
        }

        void confirm(Context context) throws PackageManager.NameNotFoundException, IOException {
            Snapshot after = new Snapshot(context);
            if (updated != after.updated || versionCode != after.versionCode
                    || !versionName.equals(after.versionName)
                    || !Arrays.equals(files, after.files) || !Arrays.equals(sizes, after.sizes)
                    || !Arrays.equals(modified, after.modified)) {
                throw new IOException("Package changed during export");
            }
        }
    }

    private static String hex(byte[] bytes) {
        final String digits = "0123456789abcdef";
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) result.append(digits.charAt((b & 255) >>> 4)).append(digits.charAt(b & 15));
        return result.toString();
    }

    private static void text(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /**
     * Call off the UI thread with a new document URI returned by ACTION_CREATE_DOCUMENT.
     * Returns the number of APKs only after the destination has successfully closed.
     * A failed write may leave an incomplete document under the user's control.
     */
    public static int export(Context context, Uri chosenNewOutput) throws IOException {
        if (chosenNewOutput == null || !ContentResolver.SCHEME_CONTENT.equals(chosenNewOutput.getScheme())
                || chosenNewOutput.getAuthority() == null || chosenNewOutput.getAuthority().isEmpty()) {
            throw new IOException("Choose a new ZIP document");
        }
        try {
            Snapshot source = new Snapshot(context);
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            StringBuilder hashes = new StringBuilder();
            byte[] block = new byte[BLOCK];
            OutputStream sink = context.getContentResolver().openOutputStream(chosenNewOutput, "w");
            if (sink == null) throw new IOException("Destination unavailable");
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(sink, BLOCK))) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (int i = 0; i < source.files.length; i++) {
                    String name = i == 0 ? "base.apk" : "split-" + i + ".apk";
                    zip.putNextEntry(new ZipEntry(name));
                    long total = 0;
                    try (FileInputStream in = new FileInputStream(source.files[i])) {
                        int n;
                        while ((n = in.read(block)) != -1) {
                            if (Thread.currentThread().isInterrupted()) throw new IOException("Export interrupted");
                            total += n;
                            if (total > source.sizes[i]) throw new IOException("APK size changed");
                            zip.write(block, 0, n);
                            sha.update(block, 0, n);
                        }
                    }
                    if (total != source.sizes[i]) throw new IOException("Incomplete APK");
                    zip.closeEntry();
                    hashes.append(hex(sha.digest())).append("  ").append(name).append('\n');
                }
                zip.flush();
                source.confirm(context);
                text(zip, "SHA256SUMS", hashes.toString());
                text(zip, "manifest.json", "{\"package\":\"" + PACKAGE
                        + "\",\"versionCode\":" + source.versionCode
                        + ",\"versionName\":" + JSONObject.quote(source.versionName)
                        + ",\"apkCount\":" + source.files.length + "}\n");
                zip.finish();
            }
            return source.files.length;
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            throw new IOException("Public package files or destination unavailable", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
    }
}
