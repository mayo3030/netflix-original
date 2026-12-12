import com.minaflix.updatable.UpdateManifest;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Locale;
import java.util.zip.ZipFile;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Run Android's real feed parser against the staged release and its public certificate. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class ReleaseTest {
    @Test public void signedPublishedReleaseMatchesItsApk() throws Exception {
        File folder=new File("../updates");
        String json=new String(Files.readAllBytes(new File(folder,"latest.json").toPath()), StandardCharsets.UTF_8);
        int code=new JSONObject(json).getInt("versionCode");
        File apk=new File(folder,"MinaFlix-Plus-"+code+".apk");
        Certificate signer;
        try(ZipFile zip=new ZipFile(apk);
            InputStream cert=zip.getInputStream(zip.getEntry("META-INF/MINAFLIX.RSA"))){
            signer=CertificateFactory.getInstance("X.509").generateCertificates(cert).iterator().next();
        }
        StringBuilder sha=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(signer.getEncoded()))
            sha.append(String.format(Locale.ROOT,"%02x",b&255));
        assertEquals("dc7d3f8090934bb189e785f7c224152da804bded0571bac3dfeecae54fe2e8f4",sha.toString());
        UpdateManifest release=UpdateManifest.parse(json,signer.getPublicKey(),sha.toString());
        assertEquals(apk.getName(),release.fileName());
        assertTrue(release.newerThan(code-1));
        assertFalse(release.newerThan(code));
        assertFalse(release.newerThan(code+1));
        release.verifyFile(apk);
    }
}
