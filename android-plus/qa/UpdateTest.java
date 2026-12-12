import com.minaflix.updatable.UpdateManifest;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Locale;
import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** All signatures in this suite use disposable, in-memory RSA keys. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class UpdateTest {
    private static final String PACKAGE = "com.minaflix.updatable";
    private static final byte[] DATA = "dummy APK body".getBytes(StandardCharsets.UTF_8);
    private static final String NOTES = "تحسين حفظ قوائم الأفلام";
    private static KeyPair signer, other;
    private static String cert, hash;

    @BeforeClass public static void fixture() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        signer = g.generateKeyPair();
        other = g.generateKeyPair();
        cert = digest("test certificate".getBytes(StandardCharsets.UTF_8));
        hash = digest(DATA);
    }

    private static String digest(byte[] bytes) throws Exception {
        StringBuilder out = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes))
            out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }

    private static JSONObject metadata() throws Exception {
        return new JSONObject().put("package", PACKAGE).put("versionCode", 111)
                .put("versionName", "1.1.1").put("size", DATA.length)
                .put("sha256", hash).put("certSha256", cert).put("notes", NOTES);
    }

    private static JSONObject sign(JSONObject entry) throws Exception {
        StringBuilder payload = new StringBuilder("MinaFlixPlus/v1");
        for (String k : new String[]{"package", "versionCode", "versionName", "size",
                                     "sha256", "certSha256", "notes"})
            payload.append('\n').append(entry.get(k));
        Signature rsa = Signature.getInstance("SHA256withRSA");
        rsa.initSign(signer.getPrivate());
        rsa.update(payload.toString().getBytes(StandardCharsets.UTF_8));
        return entry.put("signature", Base64.getEncoder().encodeToString(rsa.sign()));
    }

    private static UpdateManifest parse(JSONObject entry) throws Exception {
        return UpdateManifest.parse(entry.toString(), signer.getPublic(), cert);
    }

    private static void rejectSigned(String field, Object value) throws Exception {
        JSONObject entry = sign(metadata().put(field, value));
        assertThrows("Invalid " + field + " accepted", Exception.class, () -> parse(entry));
    }

    @Test public void signedUtf8AndVersionedLocation() throws Exception {
        UpdateManifest m = parse(sign(metadata()));
        assertEquals(111, m.versionCode);
        assertEquals("1.1.1", m.versionName);
        assertEquals(NOTES, m.notes);
        assertEquals(hash, m.sha256);
        assertEquals(DATA.length, m.size);
        assertEquals("https://raw.githubusercontent.com/mayo3030/netflix-original/"
                + "minaflix-plus/android-plus/updates/MinaFlix-Plus-111.apk", m.apkUrl());
        assertTrue(m.newerThan(110));
        assertFalse(m.newerThan(111));
        assertFalse(m.newerThan(112));
    }

    @Test public void identityAndSignerMustAgree() throws Exception {
        String signed = sign(metadata()).toString();
        assertThrows(Exception.class, () -> UpdateManifest.parse(signed, other.getPublic(), cert));
        assertThrows(Exception.class, () -> UpdateManifest.parse(signed, signer.getPublic(), hash));
        rejectSigned("package", "com.minaflix.plus");
        rejectSigned("certSha256", hash);
    }

    @Test public void metadataChangesInvalidateSignature() throws Exception {
        for (String key : new String[]{"versionCode", "versionName", "size", "notes", "sha256"}) {
            JSONObject entry = sign(metadata());
            switch (key) {
                case "versionCode": entry.put(key, 112); break;
                case "versionName": entry.put(key, "1.1.2"); break;
                case "size": entry.put(key, DATA.length + 1); break;
                case "notes": entry.put(key, NOTES + "!"); break;
                default: entry.put(key, cert);
            }
            assertThrows("Unsigned change to " + key, Exception.class, () -> parse(entry));
        }
    }

    @Test public void rejectIncompleteOrExtendedSchema() throws Exception {
        JSONObject extra = sign(metadata()).put("url", "https://example.invalid/other.apk");
        assertThrows(Exception.class, () -> parse(extra));
        JSONObject absent = sign(metadata());
        absent.remove("signature");
        assertThrows(Exception.class, () -> parse(absent));
        JSONObject broken = sign(metadata()).put("signature", "***");
        assertThrows(Exception.class, () -> parse(broken));
    }

    @Test public void numericLimitsAndTypes() throws Exception {
        for (Object size : new Object[]{0, -1, 64L * 1024 * 1024 + 1, 4294967297L, "12", 1.25})
            rejectSigned("size", size);
        for (Object code : new Object[]{0, -1, 2100000001L, 4294967297L, "111", 111.5})
            rejectSigned("versionCode", code);
        assertEquals(64L * 1024 * 1024, parse(sign(metadata().put("size", 64L * 1024 * 1024))).size);
    }

    @Test public void malformedSignedFieldsFailClosed() throws Exception {
        rejectSigned("notes", "");
        rejectSigned("notes", "first\nsecond");
        rejectSigned("notes", "first\rsecond");
        rejectSigned("notes", String.join("", Collections.nCopies(301, "a")));
        rejectSigned("sha256", hash.toUpperCase(Locale.ROOT));
        rejectSigned("sha256", hash.substring(1));
        rejectSigned("versionName", "1.1.1-beta");
        rejectSigned("versionName", "1.1");
    }

    @Test public void rejectTruncatedExtendedOrSubstitutedBytes() throws Exception {
        UpdateManifest m = parse(sign(metadata()));
        File file = File.createTempFile("fixture", ".apk", RuntimeEnvironment.getApplication().getCacheDir());
        try {
            Files.write(file.toPath(), DATA);
            m.verifyFile(file);
            byte[] altered = DATA.clone();
            altered[0] ^= 1;
            for (byte[] wrong : new byte[][]{altered, Arrays.copyOf(DATA, DATA.length - 1),
                                             Arrays.copyOf(DATA, DATA.length + 1)}) {
                Files.write(file.toPath(), wrong);
                assertThrows(Exception.class, () -> m.verifyFile(file));
            }
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }
}
