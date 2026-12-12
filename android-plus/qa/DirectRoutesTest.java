import com.minaflix.updatable.Routes;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

/** These tests check which request Android receives. Netflix controls actual playback. */
public final class DirectRoutesTest {
    private static final String NETFLIX = "com.netflix.mediaclient";
    private static final String WATCH = "https://www.netflix.com/watch/";
    private static final String TITLE = "https://www.netflix.com/title/";
    private static final String BACK_IN_ACTION = "81307099";
    private static final String EXTRACTION_2 = "81098494";
    private static final String WEDNESDAY = "81231974";

    private static final class RecordingLauncher implements Routes.Launcher {
        final List<String> urls = new ArrayList<>();
        final List<String> packages = new ArrayList<>();
        final int acceptedAttempt;

        RecordingLauncher(int acceptedAttempt) { this.acceptedAttempt = acceptedAttempt; }

        @Override public boolean launch(String url, String pkg, boolean adjacent) {
            assertFalse("Unexpected split-screen launch", adjacent);
            urls.add(url);
            packages.add(pkg);
            return urls.size() == acceptedAttempt;
        }
    }

    @Test public void movieTapsRequestWatchOnceInNetflix() {
        for (String id : Arrays.asList(BACK_IN_ACTION, EXTRACTION_2, "81160697")) {
            RecordingLauncher launcher = new RecordingLauncher(1);
            assertEquals(Routes.Result.WATCH, Routes.open(id, true, false, launcher));
            assertEquals(Arrays.asList(WATCH + id), launcher.urls);
            assertEquals(Arrays.asList(NETFLIX), launcher.packages);
        }
    }

    @Test public void rejectedWatchFallsBackToTheSameTitleInNetflix() {
        RecordingLauncher launcher = new RecordingLauncher(2);
        assertEquals(Routes.Result.TITLE, Routes.open(BACK_IN_ACTION, true, false, launcher));
        assertEquals(Arrays.asList(WATCH + BACK_IN_ACTION, TITLE + BACK_IN_ACTION), launcher.urls);
        assertEquals(Arrays.asList(NETFLIX, NETFLIX), launcher.packages);
    }

    @Test public void unavailableAppTriesOneImplicitHttpsTitleLink() {
        for (int acceptAt : new int[]{3, -1}) {
            RecordingLauncher launcher = new RecordingLauncher(acceptAt);
            assertEquals(acceptAt == 3 ? Routes.Result.BROWSER : Routes.Result.UNAVAILABLE,
                    Routes.open(EXTRACTION_2, true, false, launcher));
            assertEquals(Arrays.asList(WATCH + EXTRACTION_2, TITLE + EXTRACTION_2,
                    TITLE + EXTRACTION_2), launcher.urls);
            assertEquals(Arrays.asList(NETFLIX, NETFLIX, null), launcher.packages);
        }
    }

    @Test public void seriesOpensEpisodeSelectionWithoutInventingAnEpisode() {
        RecordingLauncher app = new RecordingLauncher(1);
        assertEquals(Routes.Result.TITLE, Routes.open(WEDNESDAY, false, false, app));
        assertEquals(Arrays.asList(TITLE + WEDNESDAY), app.urls);
        assertEquals(Arrays.asList(NETFLIX), app.packages);
        RecordingLauncher browser = new RecordingLauncher(2);
        assertEquals(Routes.Result.BROWSER, Routes.open(WEDNESDAY, false, false, browser));
        assertEquals(Arrays.asList(TITLE + WEDNESDAY, TITLE + WEDNESDAY), browser.urls);
        assertEquals(Arrays.asList(NETFLIX, null), browser.packages);
    }

    @Test public void sharedLinksProduceCanonicalWatchRequestsWithoutTrackingData() {
        for (String share : Arrays.asList(
                "شوف العودة إلى العمل على Netflix\nhttps://www.netflix.com/eg-en/title/81307099?trackId=42",
                "https://www.netflix.com/watch/81307099?t=0#preview",
                "https://netflix.com/title/81307099/", "٨١٣٠٧٠٩٩")) {
            String id = Routes.sharedId(share);
            assertEquals(share, BACK_IN_ACTION, id);
            RecordingLauncher launcher = new RecordingLauncher(1);
            assertEquals(Routes.Result.WATCH, Routes.open(id, true, false, launcher));
            assertEquals(Arrays.asList(WATCH + BACK_IN_ACTION), launcher.urls);
        }
    }

    @Test public void badSharesAndInjectedIdsNeverReachLauncher() {
        for (String share : Arrays.asList("https://www.netflix.com.example.org/watch/81307099",
                "http://netflix.com/title/81307099", TITLE + BACK_IN_ACTION + " " + WATCH + EXTRACTION_2,
                WATCH + BACK_IN_ACTION + "/../12345678", "https://example.org/?next=" + TITLE + WEDNESDAY)) {
            assertNull(share, Routes.sharedId(share));
        }
        RecordingLauncher launcher = new RecordingLauncher(1);
        for (String id : new String[]{null, "", "12345", "123456789012", "81307099?trackId=1",
                "81307099/../81098494", WATCH + BACK_IN_ACTION, "81307099\n"}) {
            assertThrows(IllegalArgumentException.class, () -> Routes.open(id, true, false, launcher));
        }
        assertTrue(launcher.urls.isEmpty());
    }

    @Test public void everyCatalogRowHasADistinctRoutableNetflixId() throws Exception {
        Set<String> ids = new HashSet<>();
        List<String> rows = Files.readAllLines(Paths.get("../assets/titles.tsv"), StandardCharsets.UTF_8);
        assertFalse(rows.isEmpty());
        for (String row : rows) {
            String[] fields = row.split("\t", -1);
            assertEquals(row, 6, fields.length);
            String id = fields[0];
            assertTrue("Duplicate ID " + id, ids.add(id));
            assertEquals(id, Routes.sharedId(Routes.title(id)));
            assertEquals(id, Routes.sharedId(Routes.watch(id)));
            boolean movie = !"series".equals(fields[3]);
            RecordingLauncher launcher = new RecordingLauncher(1);
            assertEquals(id, movie ? Routes.Result.WATCH : Routes.Result.TITLE,
                    Routes.open(id, movie, false, launcher));
            assertEquals(Arrays.asList((movie ? WATCH : TITLE) + id), launcher.urls);
            assertEquals(Arrays.asList(NETFLIX), launcher.packages);
        }
        assertTrue(ids.containsAll(Arrays.asList(BACK_IN_ACTION, EXTRACTION_2, WEDNESDAY)));
        System.out.println("Checked " + ids.size() + " distinct catalog IDs");
    }
}
