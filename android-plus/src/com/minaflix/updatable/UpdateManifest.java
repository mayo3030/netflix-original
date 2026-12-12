package com.minaflix.updatable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import org.json.JSONObject;

/** The feed cannot select an install source or override the identity of this app. */
public final class UpdateManifest {
    static final String PACKAGE="com.minaflix.updatable";
    static final String ROOT="https://raw.githubusercontent.com/mayo3030/netflix-original/minaflix-plus/android-plus/updates/";
    static final String API="https://api.github.com/repos/mayo3030/netflix-original/contents/android-plus/updates/";
    static final long LIMIT=64L*1024*1024;
    public final int versionCode;
    public final long size;
    public final String versionName,sha256,notes;
    private UpdateManifest(int code,String version,long bytes,String digest,String description){
        versionCode=code;versionName=version;size=bytes;sha256=digest;notes=description;
    }
    static void require(boolean ok) throws GeneralSecurityException {
        if(!ok)throw new GeneralSecurityException("Rejected update");
    }
    private static long number(Object value,long max) throws Exception{
        require(value instanceof Integer || value instanceof Long);
        long n=((Number)value).longValue();require(n>0&&n<=max);return n;
    }
    public static UpdateManifest parse(String json,PublicKey publicKey,String expectedCertSha256) throws Exception {
        require(json!=null&&json.length()<=16384);
        JSONObject data=new JSONObject(json);
        require(data.length()==8&&PACKAGE.equals(data.get("package")));
        for(String s:new String[]{"sha256","certSha256","signature","notes","versionName"})require(data.get(s) instanceof String);
        int code=(int)number(data.get("versionCode"),2100000000L);
        long bytes=number(data.get("size"),LIMIT);
        String version=data.getString("versionName"), hash=data.getString("sha256");
        String cert=data.getString("certSha256"), description=data.getString("notes");
        require(cert.equals(expectedCertSha256)&&cert.matches("[0-9a-f]{64}")&&hash.matches("[0-9a-f]{64}"));
        require(version.matches("[0-9]{1,9}[.][0-9]{1,9}[.][0-9]{1,9}"));
        require(!description.trim().isEmpty()&&description.length()<=300&&!description.matches("(?s).*[\\p{Cc}\\u2028\\u2029].*"));
        String payload="MinaFlixPlus/v1\n"+PACKAGE+"\n"+code+"\n"+version+"\n"+bytes+"\n"+hash+"\n"+cert+"\n"+description;
        Signature signature=Signature.getInstance("SHA256withRSA");
        signature.initVerify(publicKey);
        signature.update(payload.getBytes(StandardCharsets.UTF_8));
        require(signature.verify(Base64.getDecoder().decode(data.getString("signature"))));
        return new UpdateManifest(code,version,bytes,hash,description);
    }
    public boolean newerThan(int installed){return versionCode>installed;}
    public String fileName(){return "MinaFlix-Plus-"+versionCode+".apk";}
    public String apkUrl(){return ROOT+fileName();}
    static String hex(byte[] b){
        StringBuilder s=new StringBuilder(b.length*2);
        for(byte a:b){s.append(Character.forDigit((a&255)>>>4,16)).append(Character.forDigit(a&15,16));}
        return s.toString();
    }
    public void verifyFile(File file) throws GeneralSecurityException,IOException{
        require(file.isFile()&&file.length()==size);
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        try(FileInputStream in=new FileInputStream(file)){
            byte[] buffer=new byte[65536];
            for(int n;(n=in.read(buffer))!=-1;)hash.update(buffer,0,n);
        }
        require(sha256.equals(hex(hash.digest())));
    }
}
