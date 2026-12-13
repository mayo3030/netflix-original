package com.minaflix.updatable;

import android.content.res.AssetManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaDrm;
import android.os.Build;
import java.io.*;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

/** Offline device capabilities only. No sessions, media inputs, identifiers or license requests. */
final class PlaybackCapabilities {
    enum State {
        YES("supported","مدعوم"), NO("unsupported","غير مدعوم"), UNKNOWN("unknown","غير محدد");
        final String code,label;
        State(String code,String label){this.code=code;this.label=label;}
    }
    enum Format {
        AVC("H.264","video/avc",1920,1080,30),
        AVC_UHD("H.264","video/avc",3840,2160,60),
        HEVC("HEVC","video/hevc",3840,2160,30),
        AV1("AV1","video/av01",1920,1080,30);
        final String name,mime;
        final int width,height,rate;
        Format(String name,String mime,int width,int height,int rate){
            this.name=name;this.mime=mime;this.width=width;this.height=height;this.rate=rate;
        }
        String label(){return name+"   ·   "+(height==2160?"4K":"1080p")+"   ·   "+rate+" fps";}
    }
    interface Reader {
        boolean supported();
        String level() throws Exception;
        State decode(Format f);
    }
    static final class Device implements Reader {
        private static final UUID WIDEVINE=UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed");
        private MediaCodecInfo[] decoders;
        public boolean supported(){return MediaDrm.isCryptoSchemeSupported(WIDEVINE);}
        @SuppressWarnings("deprecation")
        public String level() throws Exception {
            // Optional provider hint, not an assertion about the level used by another app.
            MediaDrm drm=new MediaDrm(WIDEVINE);
            try{return drm.getPropertyString("securityLevel");}
            finally{if(Build.VERSION.SDK_INT>=28)drm.close();else drm.release();}
        }
        public State decode(Format f){
            if(decoders==null)decoders=new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
            if(decoders.length==0)return State.UNKNOWN;
            boolean partial=false;
            for(MediaCodecInfo codec:decoders){
                try{
                    if(codec.isEncoder())continue;
                    for(String type:codec.getSupportedTypes()){
                        if(!f.mime.equalsIgnoreCase(type))continue;
                        MediaCodecInfo.VideoCapabilities vc=codec.getCapabilitiesForType(type).getVideoCapabilities();
                        if(vc==null){partial=true;continue;}
                        if(vc.areSizeAndRateSupported(f.width,f.height,f.rate))return State.YES;
                    }
                }catch(RuntimeException|LinkageError ex){partial=true;}
            }
            return partial?State.UNKNOWN:State.NO;
        }
    }

    final State widevine;
    final String level;
    final State[] decoders=new State[Format.values().length];
    final String[] title;
    PlaybackCapabilities(Reader reader,String[] title){
        this.title=title;
        State scheme=State.UNKNOWN;
        try{scheme=reader.supported()?State.YES:State.NO;}
        catch(RuntimeException|LinkageError ignored){}
        widevine=scheme;
        String value=null;
        if(widevine==State.YES)try{
            String reported=reader.level();
            if("L1".equals(reported)||"L2".equals(reported)||"L3".equals(reported))value=reported;
        }catch(Exception|LinkageError ignored){}
        level=value;
        for(Format f:Format.values()){
            State s=State.UNKNOWN;
            try{s=reader.decode(f);}catch(RuntimeException|LinkageError ignored){}
            decoders[f.ordinal()]=s;
        }
    }
    // Restrict the report to shipped catalog rows. No personal labels or watch history.
    static String[] lookup(AssetManager assets,String id){
        if(id==null||!id.matches("[0-9]{6,11}"))return null;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(assets.open("titles.tsv"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null){
                if(!line.startsWith(id+"\t"))continue;
                String[] f=line.split("\t",-1);
                if(f.length==6)return f;
            }
        }catch(IOException ignored){}
        return null;
    }
    String json() throws JSONException {
        JSONObject root=new JSONObject(),profiles=new JSONObject();
        root.put("widevine",new JSONObject().put("support",widevine.code)
                .put("deviceLevel",level==null?JSONObject.NULL:level));
        for(Format f:Format.values())profiles.put(f.label(),decoders[f.ordinal()].code);
        root.put("decoders",profiles);
        if(title!=null){
            JSONObject m=new JSONObject().put("id",title[0]).put("name",title[1])
                    .put("kind",title[3]).put("url",Routes.title(title[0]));
            if(!title[2].isEmpty())m.put("localizedTitle",title[2]);
            if(!title[4].isEmpty())m.put("year",title[4]);
            root.put("title",m);
        }
        return root.toString(2);
    }
}
