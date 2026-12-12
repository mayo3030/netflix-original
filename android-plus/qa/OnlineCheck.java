package com.minaflix.updatable;
import android.app.Application;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.CertificateFactory;
import java.util.zip.ZipFile;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Optional post-publish smoke test. Uses production HTTPS and the committed APK's signer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class OnlineCheck {
    @Test public void fetchPublishedUpdate() throws Exception {
        File folder=new File("../updates");
        String json=new String(Files.readAllBytes(new File(folder,"latest.json").toPath()),StandardCharsets.UTF_8);
        int code=new JSONObject(json).getInt("versionCode");
        File apk=new File(folder,"MinaFlix-Plus-"+code+".apk");
        Application app=RuntimeEnvironment.getApplication();
        PackageInfo p=app.getPackageManager().getPackageInfo(app.getPackageName(),0);
        try(ZipFile zip=new ZipFile(apk);
            InputStream in=zip.getInputStream(zip.getEntry("META-INF/MINAFLIX.RSA"))){
            byte[] cert=CertificateFactory.getInstance("X.509").generateCertificates(in).iterator().next().getEncoded();
            p.signingInfo=new SigningInfo();
            Shadows.shadowOf(p.signingInfo).setSignatures(new Signature[]{new Signature(cert)});
        }
        p.setLongVersionCode(code-1);
        Shadows.shadowOf(app.getPackageManager()).installPackage(p);
        Releases releases=new Releases(app);
        UpdateManifest fetched=releases.latest();
        assertEquals(code,fetched.versionCode);
        assertTrue(fetched.newerThan(releases.code));
        assertEquals(releases.manifest(json).sha256,fetched.sha256);
        Method transfer=Releases.class.getDeclaredMethod("transfer",String.class,long.class,OutputStream.class,Releases.Progress.class,boolean.class);
        transfer.setAccessible(true);
        for(boolean api:new boolean[]{false,true}){
            File tmp=File.createTempFile("release",".apk",app.getCacheDir());
            try{
                final int[] last={-1};
                Releases.Progress progress=value->last[0]=value;
                try(OutputStream out=new FileOutputStream(tmp)){
                    transfer.invoke(releases,fetched.fileName(),fetched.size,out,progress,api);
                }
                assertEquals(100,last[0]);
                fetched.verifyFile(tmp);
                System.out.println("Verified "+tmp.length()+" bytes from GitHub "+(api?"API":"Raw"));
            }finally{Files.deleteIfExists(tmp.toPath());}
        }
    }
}
