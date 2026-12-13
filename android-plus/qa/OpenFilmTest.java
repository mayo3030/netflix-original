package com.minaflix.updatable;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpenFilmTest {
    static final byte[] data={1,2,3,4,5,6,7,8,9};
    static String sha(byte[] b)throws Exception{return UpdateManifest.hex(MessageDigest.getInstance("SHA-256").digest(b));}
    static byte[] read(InputStream stream)throws IOException{
        try(InputStream in=stream){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] b=new byte[5];
            for(int n;(n=in.read(b,1,3))!=-1;)out.write(b,1,n);
            assertEquals(-1,in.read());return out.toByteArray();
        }
    }
    static InputStream parts(byte[] source,String digest)throws IOException{
        return OpenFilm.stream((off,len)->new ByteArrayInputStream(source,(int)off,(int)len),data.length,4,digest);
    }
    @Test public void checkDownloadAndWholeMovieHash()throws Exception{
        assertArrayEquals(data,read(parts(data,sha(data))));
        assertEquals("80141336",OpenFilm.ID);
        assertTrue(OpenFilm.SOURCE.startsWith("https://s3.amazonaws.com/download.opencontent.netflix.com/TechblogAssets/Meridian/"));
        assertTrue(OpenFilm.ORIGINAL.digest.matches("[0-9a-f]{64}"));
        assertEquals(1299914020L,OpenFilm.ORIGINAL.length);
    }
    @Test public void corruptOrExcessDataMustNotReachThePlayer()throws Exception{
        assertThrows(IOException.class,()->read(parts(data,sha(new byte[]{9}))));
        assertThrows(IOException.class,()->read(OpenFilm.stream((o,n)->new ByteArrayInputStream(data),data.length,4,sha(data))));
    }
    @Test public void boundedRetriesAndShortRanges()throws Exception{
        int[] calls={0};
        assertThrows(EOFException.class,()->read(OpenFilm.stream((o,n)->{
            calls[0]++;return new ByteArrayInputStream(new byte[0]);
        },9,4,sha(data))));
        assertEquals(3,calls[0]);
        List<Long> offsets=new ArrayList<>();
        assertArrayEquals(data,read(OpenFilm.stream((o,n)->{
            offsets.add(o);return new ByteArrayInputStream(data,(int)o,o==0?2:(int)n);
        },9,4,sha(data))));
        assertEquals(Arrays.asList(0L,2L,4L,8L),offsets);
    }
    @Test public void closingEarlyClosesTheOnlyOpenRequest()throws Exception{
        int[] calls={0};boolean[] closed={false};
        InputStream stream=OpenFilm.stream((o,n)->{
            calls[0]++;
            return new ByteArrayInputStream(data){@Override public void close(){closed[0]=true;}};
        },9,4,sha(data));
        assertEquals(0,calls[0]);assertEquals(1,stream.read());stream.close();
        assertEquals(1,calls[0]);assertTrue(closed[0]);assertThrows(IOException.class,stream::read);
    }
}
