package com.minaflix.updatable;

import android.app.Application;
import android.net.Uri;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Exercise the real file transaction with synthetic bytes and a deterministic validation callback. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class OfflineFilesTest {
    private static final String FIRST = "81307099";
    private static final String SECOND = "81098494";
    private static final byte[] OLD = {1, 3, 5};
    private static final byte[] NEW = {2, 4, 6, 8};
    private Application app;
    private File saved, folder;

    @Before public void setup() throws Exception {
        app = RuntimeEnvironment.getApplication();
        saved = OfflineFiles.file(app, FIRST);
        folder = saved.getParentFile();
        Files.createDirectories(folder.toPath());
        Files.write(saved.toPath(), OLD);
    }

    private void unchanged() throws Exception {
        assertArrayEquals(OLD, Files.readAllBytes(saved.toPath()));
        assertEquals(Collections.singletonList(FIRST), OfflineFiles.ids(app));
        assertArrayEquals(new String[]{saved.getName()}, folder.list());
    }

    @Test public void completeUnknownLengthInputReplacesOnlyAfterValidation() throws Exception {
        byte[] bytes = new byte[400001];
        new Random(41).nextBytes(bytes);
        long[] progress = {-1};
        Files.write(new File(folder, "copy-interrupted.part").toPath(), OLD);
        OfflineFiles.stage(app, FIRST, new ByteArrayInputStream(bytes), -1, (done, total) -> {
            assertEquals(-1, total);
            assertTrue(done >= progress[0]);
            progress[0] = done;
            return true;
        }, pending -> {
            assertEquals(bytes.length, progress[0]);
            assertArrayEquals(bytes, Files.readAllBytes(pending.toPath()));
            assertArrayEquals(OLD, Files.readAllBytes(saved.toPath()));
            assertEquals(Collections.singletonList(FIRST), OfflineFiles.ids(app));
            assertFalse(OfflineFiles.remove(app, FIRST));
        });
        assertArrayEquals(bytes, Files.readAllBytes(saved.toPath()));
        assertArrayEquals(new String[]{saved.getName()}, folder.list());
    }

    @Test public void cancellationKeepsExistingCopyAndReleasesWriter() throws Exception {
        assertThrows(InterruptedIOException.class, () -> OfflineFiles.stage(app, FIRST,
                new ByteArrayInputStream(NEW), NEW.length, (done, total) -> {
                    assertEquals(NEW.length, total);
                    return done == 0;
                }, pending -> fail("Cancelled before validation")));
        unchanged();
        OfflineFiles.stage(app, FIRST, new ByteArrayInputStream(NEW), NEW.length, null, pending -> {});
        assertArrayEquals(NEW, Files.readAllBytes(saved.toPath()));
    }

    @Test public void cancellationDuringValidationDoesNotPublish() throws Exception {
        boolean[] cancelled = {false};
        assertThrows(InterruptedIOException.class, () -> OfflineFiles.stage(app, FIRST,
                new ByteArrayInputStream(NEW), -1, (done, total) -> !cancelled[0],
                pending -> cancelled[0] = true));
        unchanged();
    }

    @Test public void sizeMismatchEmptyOrOversizeNeverPublishes() throws Exception {
        for (long size : new long[]{0, NEW.length - 1, NEW.length + 1, Long.MAX_VALUE}) {
            assertThrows(IOException.class, () -> OfflineFiles.stage(app, FIRST,
                    new ByteArrayInputStream(NEW), size, null, pending -> fail("Invalid size")));
            unchanged();
        }
        assertThrows(IOException.class, () -> OfflineFiles.stage(app, FIRST,
                new ByteArrayInputStream(new byte[0]), -1, null, pending -> fail("Empty video")));
        unchanged();
    }

    @Test public void failedProviderCloseAndBadVideoKeepOldCopy() throws Exception {
        assertThrows(IOException.class, () -> OfflineFiles.stage(app, FIRST,
                new ByteArrayInputStream(NEW) {
                    @Override public void close() throws IOException { throw new IOException("Provider failed"); }
                }, -1, null, pending -> fail("Close failed")));
        unchanged();
        assertThrows(IOException.class, () -> OfflineFiles.stage(app, FIRST,
                new ByteArrayInputStream(NEW), -1, null, pending -> { throw new IOException("No video track"); }));
        unchanged();
    }

    @Test public void inputIsRestrictedToExternalContentDocuments() throws Exception {
        for (Uri uri : new Uri[]{null, Uri.fromFile(saved), Uri.parse("https://example.org/test.mp4"),
                Uri.parse("content:///none"), Uri.parse("content://" + UpdateFile.AUTHORITY + "/video"),
                Uri.parse("content://0@" + UpdateFile.AUTHORITY + "/video")}) {
            assertThrows(IOException.class, () -> OfflineFiles.save(app, FIRST, uri, null));
        }
        for (String id : new String[]{null, "", "../123456", "12345", "123456789012", "123456.mp4"}) {
            assertThrows(IllegalArgumentException.class, () -> OfflineFiles.file(app, id));
            assertFalse(OfflineFiles.has(app, id));
            assertFalse(OfflineFiles.remove(app, id));
        }
        unchanged();
    }

    @Test public void newestFirstIgnoresTempEmptyAndMalformedNames() throws Exception {
        File other = OfflineFiles.file(app, SECOND);
        Files.write(other.toPath(), NEW);
        assertTrue(saved.setLastModified(1500000000000L));
        assertTrue(other.setLastModified(1600000000000L));
        Files.write(new File(folder, "123456.video").toPath(), new byte[0]);
        Files.write(new File(folder, "copy-stale.part").toPath(), NEW);
        Files.write(new File(folder, "other.video").toPath(), NEW);
        assertEquals(Arrays.asList(SECOND, FIRST), OfflineFiles.ids(app));
        assertFalse(new File(folder, "copy-stale.part").exists());
        assertTrue(new File(folder, "other.video").exists());
        assertTrue(OfflineFiles.remove(app, SECOND));
        assertFalse(OfflineFiles.has(app, SECOND));
        assertTrue(OfflineFiles.has(app, FIRST));
        assertEquals(Collections.singletonList(FIRST), OfflineFiles.ids(app));
        assertArrayEquals(OLD, Files.readAllBytes(saved.toPath()));
    }
}
