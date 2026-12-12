import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.net.Uri;
import com.minaflix.updatable.PackageArchive;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Synthetic package records refer to disposable dummy bytes only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ArchiveTest {
    private Application app;
    private Uri output;
    private ByteArrayOutputStream bytes;
    private File folder;
    private static final String PKG = "com.netflix.mediaclient";

    @Before public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        output = Uri.parse("content://test.documents/created/backup.zip");
        bytes = new ByteArrayOutputStream();
        folder = Files.createTempDirectory(app.getCacheDir().toPath(), "archive-").toFile();
        Shadows.shadowOf(app.getContentResolver()).registerOutputStream(output, bytes);
    }

    private File part(String name, byte[] data) throws IOException {
        File f = new File(folder, name);
        Files.write(f.toPath(), data);
        return f;
    }

    private PackageInfo install(File base, File... splits) throws Exception {
        PackageInfo p = new PackageInfo();
        p.packageName = PKG;
        p.versionName = "1.0-test";
        p.setLongVersionCode(100);
        p.lastUpdateTime = 50;
        p.applicationInfo = new ApplicationInfo();
        p.applicationInfo.packageName = PKG;
        p.applicationInfo.publicSourceDir = base.getAbsolutePath();
        p.applicationInfo.sourceDir = new File(folder, "not-public.apk").getAbsolutePath();
        if (splits.length != 0) {
            p.applicationInfo.splitPublicSourceDirs = new String[splits.length];
            p.splitNames = new String[splits.length];
            for (int i = 0; i < splits.length; i++) {
                p.splitNames[i] = "dummy-" + i;
                p.applicationInfo.splitPublicSourceDirs[i] = splits[i].getAbsolutePath();
            }
        }
        Shadows.shadowOf(app.getPackageManager()).installPackage(p);
        return p;
    }

    private Map<String,byte[]> read() throws IOException {
        Map<String,byte[]> result = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] data = new byte[8192];
                int n;
                while ((n = zin.read(data)) != -1) out.write(data,0,n);
                assertNull(result.put(entry.getName(), out.toByteArray()));
            }
        }
        return result;
    }
    private void expectFailure(Uri chosen) {
        try {
            PackageArchive.export(app,chosen);
            fail("Export was incorrectly reported as successful");
        } catch (IOException expected) {
            assertNotNull(expected);
        }
    }
    private String sha(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,digest));
    }
    @Test public void splitSetIsExactAndHashesMatch() throws Exception {
        byte[] b = new byte[260001], s1 = {1,2,3,4}, s2 = {2,3,6};
        new Random(3).nextBytes(b);
        install(part("synthetic-base.apk",b),part("hi.apk",s1),part("lo.apk",s2));
        part("unlisted.apk", new byte[]{77});
        assertEquals("1.0-test",PackageArchive.version(app));
        assertEquals(3,PackageArchive.export(app,output));
        Map<String,byte[]> entries = read();
        assertEquals(Arrays.asList("base.apk","split-1.apk","split-2.apk","SHA256SUMS","manifest.json"),
                new ArrayList<>(entries.keySet()));
        assertArrayEquals(b,entries.get("base.apk"));
        assertArrayEquals(s1,entries.get("split-1.apk"));
        assertArrayEquals(s2,entries.get("split-2.apk"));
        assertEquals(sha(b)+"  base.apk\n"+sha(s1)+"  split-1.apk\n"+sha(s2)+"  split-2.apk\n",
                new String(entries.get("SHA256SUMS"),StandardCharsets.UTF_8));
        JSONObject json = new JSONObject(new String(entries.get("manifest.json"),StandardCharsets.UTF_8));
        assertEquals(4,json.length());
        assertEquals(PKG,json.getString("package"));
        assertEquals("1.0-test",json.getString("versionName"));
        assertEquals(100L,json.getLong("versionCode"));
        assertEquals(3,json.getInt("apkCount"));
    }
    @Test public void singlePart() throws Exception {
        install(part("single.apk",new byte[]{5}));
        assertEquals(1,PackageArchive.export(app,output));
        assertEquals(3,read().size());
    }
    @Test public void missingPackageDoesNotCreateOutput() {
        assertNull(PackageArchive.version(app));
        expectFailure(output); assertEquals(0,bytes.size());
    }
    @Test public void absentOrDuplicatePartFailsBeforeWriting() throws Exception {
        File base=part("single.apk",new byte[]{1});
        install(base,new File(folder,"absent.apk"));
        expectFailure(output); assertEquals(0,bytes.size());
        install(base,base);
        expectFailure(output); assertEquals(0,bytes.size());
    }
    @Test public void invalidDocumentRejected() throws Exception {
        File base = part("single.apk",new byte[]{23});
        install(base);
        expectFailure(null); expectFailure(Uri.fromFile(base));
        assertArrayEquals(new byte[]{23},Files.readAllBytes(base.toPath()));
    }
    @Test public void destinationFailurePropagates() throws Exception {
        install(part("single.apk",new byte[]{7}));
        Shadows.shadowOf(app.getContentResolver()).registerOutputStream(output, new OutputStream(){
            @Override public void write(int b) throws IOException { throw new IOException("Disk full"); }
        });
        expectFailure(output);
    }
    @Test public void packageChangedDuringBackup() throws Exception {
        final PackageInfo pkg = install(part("single.apk",new byte[]{7}));
        Shadows.shadowOf(app.getContentResolver()).registerOutputStreamSupplier(output,()->{
            pkg.setLongVersionCode(101);
            pkg.lastUpdateTime++;
            Shadows.shadowOf(app.getPackageManager()).installPackage(pkg);
            return bytes;
        });
        expectFailure(output);
        assertFalse(read().containsKey("manifest.json"));
    }
}
