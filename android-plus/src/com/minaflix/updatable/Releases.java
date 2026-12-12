package com.minaflix.updatable;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

/** Fetch only signed, manually published releases. No account access or download telemetry. */
final class Releases {
    private final Context app;
    private final PackageManager pm;
    private final PackageInfo current;
    private final byte[] signer;
    private final X509Certificate cert;
    final int code;
    final String version;
    interface Progress {void report(int percent);}
    @SuppressWarnings("deprecation") private static int flags(){
        return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    }
    @SuppressWarnings("deprecation") private static byte[] fingerprint(PackageInfo info)throws Exception{
        UpdateManifest.require(info!=null&&UpdateManifest.PACKAGE.equals(info.packageName));
        Signature[] set=Build.VERSION.SDK_INT>=28?(info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()):info.signatures;
        UpdateManifest.require(set!=null&&set.length==1);
        return set[0].toByteArray();
    }
    @SuppressWarnings("deprecation") private static long version(PackageInfo p){
        return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
    }
    Releases(Context context)throws Exception{
        app=context.getApplicationContext();pm=app.getPackageManager();
        current=pm.getPackageInfo(app.getPackageName(),flags());signer=fingerprint(current);
        cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(signer));
        version=current.versionName;code=(int)version(current);
    }
    private static String endpoint(String filename,boolean api){
        String base=api?UpdateManifest.API+filename+"?ref=minaflix-plus":UpdateManifest.ROOT+filename;
        return filename.equals("latest.json")?base+(api?"&":"?")+"t="+System.currentTimeMillis():base;
    }
    private void transfer(String name,long max,OutputStream out,Progress listener,boolean api)throws Exception{
        HttpsURLConnection con=(HttpsURLConnection)new URL(endpoint(name,api)).openConnection();
        try{
            con.setInstanceFollowRedirects(false);con.setUseCaches(false);
            con.setRequestProperty("Accept",api?"application/vnd.github.raw+json":"*/*");
            con.setRequestProperty("User-Agent","MinaFlix-Plus/"+version);
            con.setRequestProperty("Accept-Encoding","identity");con.setRequestProperty("Cache-Control","no-cache");
            con.setConnectTimeout(12000);con.setReadTimeout(22000);
            int status=con.getResponseCode();
            if(status!=200)throw new IOException("GitHub "+status);
            long contentLength=con.getContentLengthLong();
            if(contentLength>max)throw new IOException("Oversized response");
            long received=0;int last=-1;
            try(InputStream in=new BufferedInputStream(con.getInputStream())){
                byte[] b=new byte[32768];
                for(int n;(n=in.read(b))!=-1;){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    received+=n;if(received>max)throw new IOException("Oversized response");
                    out.write(b,0,n);
                    int progress=(int)(100*received/max);
                    if(listener!=null&&progress!=last){listener.report(progress);last=progress;}
                }
            }
            if(received==0||(contentLength>=0&&received!=contentLength)||(listener!=null&&received!=max))
                throw new IOException("Incomplete response");
        }finally{con.disconnect();}
    }
    UpdateManifest manifest(String json)throws Exception{
        return UpdateManifest.parse(json,cert.getPublicKey(),UpdateManifest.hex(MessageDigest.getInstance("SHA-256").digest(signer)));
    }
    UpdateManifest latest()throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try{transfer("latest.json",16384,out,null,false);}
        catch(IOException first){if(Thread.currentThread().isInterrupted())throw first;out.reset();transfer("latest.json",16384,out,null,true);}
        return manifest(new String(out.toByteArray(),StandardCharsets.UTF_8));
    }
    @SuppressWarnings("deprecation")
    static int archiveFlags(int sdk){
        // Android 9 collects the archive certificate only when GET_SIGNATURES is requested.
        // Also ask for SigningInfo and always validate the current signer on API 28+.
        return sdk>=28 ? (PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES)
                       : PackageManager.GET_SIGNATURES;
    }
    private void check(UpdateManifest update,File f)throws Exception{
        UpdateManifest.require(update.newerThan(code));
        update.verifyFile(f);
        PackageInfo incoming=pm.getPackageArchiveInfo(f.getAbsolutePath(),archiveFlags(Build.VERSION.SDK_INT));
        UpdateManifest.require(Arrays.equals(signer,fingerprint(incoming))&&version(incoming)==update.versionCode&&
            update.versionName.equals(incoming.versionName)&&version(pm.getPackageInfo(app.getPackageName(),0))<update.versionCode);
    }
    synchronized File obtain(UpdateManifest release,Progress listener)throws Exception{
        UpdateManifest.require(release.newerThan(code));
        File folder=UpdateFile.folder(app);
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("No application cache");
        File result=new File(folder,release.sha256+".apk");
        if(result.isFile()){
            try{check(release,result);return result;}catch(Exception broken){result.delete();}
        }
        File tmp=File.createTempFile("incoming-",".apk",folder);
        try{
            try(FileOutputStream out=new FileOutputStream(tmp)){
                transfer(release.fileName(),release.size,out,listener,false);
            }catch(IOException first){
                if(Thread.currentThread().isInterrupted())throw first;
                try(FileOutputStream out=new FileOutputStream(tmp)){transfer(release.fileName(),release.size,out,listener,true);}
            }
            check(release,tmp);
            if(!tmp.renameTo(result))throw new IOException("Cache write failed");
            return result;
        }finally{tmp.delete();}
    }
    void expire(){
        File[] entries=UpdateFile.folder(app).listFiles();
        if(entries!=null)for(File f:entries)if(f.getName().endsWith(".apk")&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
    }
}
