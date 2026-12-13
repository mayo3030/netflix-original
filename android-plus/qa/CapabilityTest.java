package com.minaflix.updatable;

import static org.junit.Assert.*;
import com.minaflix.updatable.PlaybackCapabilities.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public final class CapabilityTest {
    private static class Sample implements Reader {
        String value;
        int calls;
        Sample(String value){this.value=value;}
        public boolean supported(){return true;}
        public String level(){calls++;return value;}
        public State decode(Format f){return f==Format.AVC?State.YES:State.NO;}
    }
    @Test public void levelsDoNotPredictVideoDecoderSupport()throws Exception{
        for(String level:new String[]{"L1","L2","L3"}){
            PlaybackCapabilities c=new PlaybackCapabilities(new Sample(level),null);
            assertEquals(level,c.level);
            assertEquals(State.YES,c.widevine);
            assertEquals(State.YES,c.decoders[Format.AVC.ordinal()]);
            assertEquals(State.NO,c.decoders[Format.AVC_UHD.ordinal()]);
            JSONObject json=new JSONObject(c.json());
            assertEquals(2,json.length());
            assertEquals(level,json.getJSONObject("widevine").getString("deviceLevel"));
            assertEquals(4,json.getJSONObject("decoders").length());
        }
    }
    @Test public void unsupportedDoesNotInvokeProvider(){
        Sample sample=new Sample("L1"){@Override public boolean supported(){return false;}};
        PlaybackCapabilities c=new PlaybackCapabilities(sample,null);
        assertEquals(0,sample.calls);assertEquals(State.NO,c.widevine);assertNull(c.level);
    }
    @Test public void failingQueriesRemainIndependent(){
        Sample sample=new Sample("L1"){
            public boolean supported(){throw new UnsatisfiedLinkError();}
            public State decode(Format f){if(f==Format.HEVC)throw new IllegalStateException();return super.decode(f);}
        };
        PlaybackCapabilities c=new PlaybackCapabilities(sample,null);
        assertEquals(State.UNKNOWN,c.widevine);
        assertEquals(0,sample.calls);assertNull(c.level);
        assertEquals(State.UNKNOWN,c.decoders[Format.HEVC.ordinal()]);
        assertEquals(State.YES,c.decoders[Format.AVC.ordinal()]);
        assertEquals(State.NO,c.decoders[Format.AV1.ordinal()]);
    }
    @Test public void missingLevelDoesNotOverrideSchemeSupport()throws Exception{
        for(Sample s:new Sample[]{new Sample("L1-other-value"),new Sample(null),
                new Sample(""){public String level(){throw new UnsupportedOperationException();}}}){
            PlaybackCapabilities c=new PlaybackCapabilities(s,null);
            assertEquals(State.YES,c.widevine);assertNull(c.level);
            assertFalse(c.json().contains("other-value"));
            assertTrue(new JSONObject(c.json()).getJSONObject("widevine").isNull("deviceLevel"));
        }
    }
    @Test public void onlyBuiltInTitlesAreIncluded()throws Exception{
        android.content.res.AssetManager assets=RuntimeEnvironment.getApplication().getAssets();
        for(String id:new String[]{null,"","/tmp/video","81307099?extra=unknown","00000000000"})
            assertNull(PlaybackCapabilities.lookup(assets,id));
        PlaybackCapabilities c=new PlaybackCapabilities(new Sample("L1"),PlaybackCapabilities.lookup(assets,"81307099"));
        JSONObject t=new JSONObject(c.json()).getJSONObject("title");
        assertEquals("Back in Action",t.getString("name"));
        assertEquals("العودة إلى العمل",t.getString("localizedTitle"));
        assertEquals("2025",t.getString("year"));
        assertEquals("movie",t.getString("kind"));
        assertEquals("https://www.netflix.com/title/81307099",t.getString("url"));
    }
}
