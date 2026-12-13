package com.minaflix.updatable;

import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.net.ssl.HttpsURLConnection;

/** Only the public, openly licensed test short. No configurable origin or member credentials. */
enum OpenFilm {
    ORIGINAL;
    static final String ID="80141336";
    static final String SOURCE="https://s3.amazonaws.com/download.opencontent.netflix.com/TechblogAssets/Meridian/encodes/Meridian_3840x2160_5994fps_SDR.mp4";
    static final int PART_BYTES=16*1024*1024;
    final int height=2160;
    final long length=1299914020L;
    final String digest="526b5dad800cdbd7f208bd35d717928bda0ee712a2dd21a6326a43a80717e496";

    interface Fetcher { InputStream open(long offset,long bytes)throws IOException; }
    private InputStream connect(long offset,long bytes)throws IOException{
        HttpsURLConnection http=(HttpsURLConnection)new URL(SOURCE).openConnection();
        String range=offset+"-"+(offset+bytes-1);
        try{
            http.setConnectTimeout(12000);http.setReadTimeout(22000);http.setUseCaches(false);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("Accept-Encoding","identity");
            http.setRequestProperty("Range","bytes="+range);
            if(http.getResponseCode()!=206||!("bytes "+range+"/"+length).equals(http.getHeaderField("Content-Range")))
                throw new IOException("Unexpected range");
            long actual=http.getContentLengthLong();
            if(actual>=0&&actual!=bytes)throw new IOException("Unexpected size");
            return new FilterInputStream(new BufferedInputStream(http.getInputStream(),65536)){
                @Override public void close()throws IOException{try{super.close();}finally{http.disconnect();}}
            };
        }catch(IOException|RuntimeException ex){http.disconnect();throw ex;}
    }
    InputStream download()throws IOException{
        return stream(this::connect,length,PART_BYTES,digest);
    }
    // Open lazily after the disk space check, retry transient transport failures from the
    // first missing byte, verify the whole file before exposing it to the Android decoder.
    static InputStream stream(Fetcher fetch,long size,int block,String expected)throws IOException{
        final MessageDigest hash;
        try{hash=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException ex){throw new IOException(ex);}
        return new InputStream(){
            private InputStream part;
            private long remaining=size;
            private int unread,retries;
            private boolean verified,closed;
            @Override public int read()throws IOException{
                byte[] b=new byte[1];int n=read(b,0,1);return n<0?-1:b[0]&255;
            }
            private void end()throws IOException{
                if(part!=null){InputStream old=part;part=null;old.close();}
            }
            @Override public int read(byte[] b,int off,int len)throws IOException{
                if(closed)throw new IOException("Closed");
                if(len==0)return 0;
                if(verified)return -1;
                if(unread==0&&part!=null){
                    if(part.read()!=-1)throw new IOException("Excess data");
                    end();retries=0;
                }
                if(remaining==0){
                    if(!expected.equals(UpdateManifest.hex(hash.digest())))throw new IOException("Movie integrity check failed");
                    verified=true;return -1;
                }
                if(unread==0)unread=(int)Math.min(block,remaining);
                while(true){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    try{
                        if(part==null)part=fetch.open(size-remaining,unread);
                        int n=part.read(b,off,Math.min(len,unread));
                        if(n<=0)throw new EOFException("Incomplete movie");
                        hash.update(b,off,n);remaining-=n;unread-=n;return n;
                    }catch(IOException lost){end();if(++retries>2)throw lost;}
                }
            }
            @Override public void close()throws IOException{closed=true;end();}
        };
    }
}
