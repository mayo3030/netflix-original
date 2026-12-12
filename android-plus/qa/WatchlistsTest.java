import android.content.Context;
import com.minaflix.updatable.Watchlists;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WatchlistsTest {
    private static final String FIRST = "81307099", NEXT = "81098494";
    private Context context;
    private Watchlists data;

    @Before public void reset() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("plus_watchlists", Context.MODE_PRIVATE).edit().clear().commit();
        data = new Watchlists(context);
    }

    @Test public void firstListAndDefensiveCopies() {
        assertEquals(Collections.singletonList("أفلامي"), data.lists());
        assertEquals("أفلامي", data.active());
        assertFalse(data.delete());
        assertTrue(data.add(FIRST, "  العودة إلى العمل  "));
        assertTrue(data.add(NEXT, "Extraction 2"));
        assertFalse(data.add(FIRST, "Overwrite"));
        data.lists().clear();
        data.ids().clear();
        assertEquals(Arrays.asList(NEXT, FIRST), data.ids());
        assertEquals("العودة إلى العمل", data.label(FIRST));
        data = new Watchlists(context);
        assertEquals(Arrays.asList(NEXT, FIRST), data.ids());
        assertEquals("العودة إلى العمل", data.label(FIRST));
    }

    @Test public void unicodeNamesAndLimits() {
        String emoji = String.join("", Collections.nCopies(32, "🎞"));
        assertFalse(data.create(null));
        assertFalse(data.create("  \u00a0\t"));
        assertFalse(data.create("  أفلامي "));
        assertFalse(data.create(emoji + "a"));
        assertTrue(data.create("  " + emoji + "  "));
        assertEquals(emoji, data.active());
        assertFalse(data.create(emoji));
        assertFalse(data.rename("أفلامي"));
        assertFalse(data.rename("\n\n"));
        assertFalse(data.rename("a\nb"));
        data.select("unknown");
        assertEquals(emoji, data.active());
        assertTrue(data.rename("  للرحلة  "));
        assertEquals("للرحلة", new Watchlists(context).active());
    }

    @Test public void renameAndSelectionPreserveContentsAndOrder() {
        assertTrue(data.add(FIRST, "First"));
        assertTrue(data.create("Road"));
        assertTrue(data.add(NEXT, "Next"));
        assertTrue(data.create("Family"));
        data.select("Road");
        assertTrue(data.rename("Trip"));
        assertEquals(Arrays.asList("أفلامي", "Trip", "Family"), data.lists());
        data = new Watchlists(context);
        assertEquals("Trip", data.active());
        assertTrue(data.contains(NEXT));
        assertFalse(data.contains(FIRST));
        data.select(" أفلامي ");
        assertEquals("أفلامي", new Watchlists(context).active());
        assertTrue(data.contains(FIRST));
        assertFalse(data.contains(NEXT));
    }

    @Test public void sharedTitlePrunesOnlyAfterLastRemoval() {
        assertTrue(data.add(FIRST, "Back in Action"));
        data.setSeen(FIRST, true);
        assertTrue(data.create("Trip"));
        assertTrue(data.add(FIRST, ""));
        assertEquals("Back in Action", data.label(FIRST));
        assertTrue(data.seen(FIRST));
        assertTrue(data.remove(FIRST));
        assertFalse(data.remove(FIRST));
        assertTrue(data.seen(FIRST));
        assertTrue(data.add(FIRST, null));
        assertTrue(data.add(NEXT, "Temp"));
        data.setSeen(NEXT, true);
        assertTrue(data.delete());
        data = new Watchlists(context);
        assertTrue(data.seen(FIRST));
        assertFalse(data.seen(NEXT));
        assertEquals("", data.label(NEXT));
        data.setSeen(FIRST, false);
        assertFalse(new Watchlists(context).seen(FIRST));
        data.setSeen(FIRST, true);
        assertTrue(data.remove(FIRST));
        data = new Watchlists(context);
        assertFalse(data.seen(FIRST));
        assertEquals("", data.label(FIRST));
    }

    @Test public void rejectMalformedIdsAndUnlistedFlags() {
        for (String id : new String[]{null, "", "12", "-123456", "12345", "123456789012",
                " 123456", "١٢٣٤٥٦", "123456\n", "https://www.netflix.com/title/81307099"}) {
            assertFalse(data.add(id, "No"));
            data.setSeen(id, true);
            assertFalse(data.contains(id));
            assertFalse(data.seen(id));
            assertEquals("", data.label(id));
            assertFalse(data.remove(id));
        }
        data.setSeen(FIRST, true);
        assertFalse(data.seen(FIRST));
        assertTrue(data.ids().isEmpty());
        assertTrue(data.add("012345", null));
        assertTrue(data.add("01234567890", ""));
        assertEquals(Arrays.asList("01234567890", "012345"), new Watchlists(context).ids());
    }
}
