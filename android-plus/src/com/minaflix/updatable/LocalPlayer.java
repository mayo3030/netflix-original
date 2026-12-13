package com.minaflix.updatable;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Locale;

/** Foreground playback of private files and the one explicitly requested open short. */
final class LocalPlayer extends FrameLayout implements TextureView.SurfaceTextureListener {
    private static final int RED=0xffff2649, WHITE=0xffffffff;
    private final File file;
    private final String id, stamp;
    private final SharedPreferences resume;
    private final TextureView video;
    private final LinearLayout controls;
    private final Kit.Glyph action;
    private final FrameLayout button;
    private final TextView time, full;
    private final SeekBar seek;
    private final ProgressBar loading;
    private final Runnable onError;
    private final AudioManager audio;
    private final AudioAttributes attrs=new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
    private final AudioFocusRequest focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener(change->{if(change<0)pause();}).build();
    private Surface output;
    private MediaPlayer media;
    private MediaSession session;
    private boolean ready, wanted, closed, scrubbing, seeking, focused;
    private int duration, position;
    private long savedAt;
    private final Runnable hide=()->{if(wanted&&ready&&!scrubbing)hideBar();};
    private final Runnable update=new Runnable(){
        @Override public void run(){
            if(closed||!ready||!wanted)return;
            if(!scrubbing&&!seeking){
                position=readPosition();
                display(position);
                if(SystemClock.elapsedRealtime()-savedAt>=5000)save();
            }
            postDelayed(this,450);
        }
    };

    LocalPlayer(Activity activity,File file,String id,Runnable toggleFull,Runnable onError){
        super(activity);
        this.file=file;this.id=id;this.onError=onError;
        if(file==null&&!OpenFilm.ID.equals(id))throw new IllegalArgumentException("Unknown video");
        stamp=file==null?"meridian-2016-net":file.length()+"-"+file.lastModified();
        resume=activity.getSharedPreferences("local_video_resume",Context.MODE_PRIVATE);
        if(stamp.equals(resume.getString(id+".stamp","")))position=Math.max(0,resume.getInt(id,0));
        audio=activity.getSystemService(AudioManager.class);
        setBackgroundColor(0xff030306);setLayoutDirection(LAYOUT_DIRECTION_LTR);
        video=new TextureView(activity);video.setOpaque(false);
        video.setSurfaceTextureListener(this);
        addView(video,new LayoutParams(-1,-1));
        video.setContentDescription("عرض أدوات الفيديو");
        loading=new ProgressBar(activity);
        loading.setIndeterminateTintList(ColorStateList.valueOf(RED));
        addView(loading,new LayoutParams(dp(34),dp(34),Gravity.CENTER));

        controls=new LinearLayout(activity);
        video.setOnClickListener(v->{if(!wanted)play();else if(controls.isShown())hideBar();else showBar();});
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        controls.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000,0xb0000000,0xf3000000}));
        controls.setPadding(0,dp(14),0,dp(2));
        action=new Kit.Glyph(activity,"play",WHITE);
        // Glyph draws into its whole bounds, so a separate host gives it a large touch target.
        button=new FrameLayout(activity);
        button.addView(action,new LayoutParams(dp(22),dp(22),Gravity.CENTER));
        button.setOnClickListener(v->{if(wanted)pause();else play();});
        button.setContentDescription("تشغيل الفيديو");button.setFocusable(true);
        controls.addView(button,dp(48),dp(48));
        seek=new SeekBar(activity);seek.setContentDescription("موضع التشغيل");
        seek.setLayoutDirection(LAYOUT_DIRECTION_LTR);seek.setEnabled(false);
        seek.setProgressTintList(ColorStateList.valueOf(RED));
        seek.setThumbTintList(ColorStateList.valueOf(RED));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x60ffffff));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onStartTrackingTouch(SeekBar bar){scrubbing=true;showBar();}
            @Override public void onProgressChanged(SeekBar bar,int ms,boolean user){
                if(user){time.setText(clock(ms)+" / "+clock(duration));if(!scrubbing)jump(ms);}
            }
            @Override public void onStopTrackingTouch(SeekBar bar){scrubbing=false;jump(bar.getProgress());}
        });
        controls.addView(seek,new LinearLayout.LayoutParams(0,dp(48),1));
        time=new TextView(activity);time.setTextColor(WHITE);time.setTextSize(12);
        time.setTextDirection(TEXT_DIRECTION_LTR);time.setSingleLine();time.setGravity(Gravity.CENTER);
        time.setText("0:00 / 0:00");
        controls.addView(time,-2,dp(48));
        full=new TextView(activity);full.setTextColor(WHITE);full.setTextSize(25);
        full.setGravity(Gravity.CENTER);full.setFocusable(true);setExpanded(false);
        full.setOnClickListener(v->{showBar();toggleFull.run();});
        controls.addView(full,dp(48),dp(48));
        addView(controls,new LayoutParams(-1,-2,Gravity.BOTTOM));
    }

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private static String clock(int ms){
        int s=Math.max(0,ms/1000);
        return s>=3600?String.format(Locale.US,"%d:%02d:%02d",s/3600,s/60%60,s%60):
                String.format(Locale.US,"%d:%02d",s/60,s%60);
    }
    void setExpanded(boolean expanded){
        full.setText(expanded?"↙︎":"↗︎");
        full.setContentDescription(expanded?"تصغير الشاشة":"ملء الشاشة");
    }
    private void hideBar(){removeCallbacks(hide);controls.setVisibility(INVISIBLE);}
    private void showBar(){
        controls.setVisibility(VISIBLE);removeCallbacks(hide);
        AccessibilityManager a=getContext().getSystemService(AccessibilityManager.class);
        if(ready&&wanted&&!scrubbing&&(a==null||!a.isTouchExplorationEnabled()))postDelayed(hide,3500);
    }
    private void display(int ms){seek.setProgress(ms);time.setText(clock(ms)+" / "+clock(duration));}
    private void reflectState(){
        action.key=wanted?"pause":"play";action.invalidate();
        button.setContentDescription(wanted?"إيقاف مؤقت":"تشغيل الفيديو");
        setKeepScreenOn(wanted&&ready);showBar();
        if(session!=null){
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SEEK_TO)
                    .setState(wanted?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,wanted?1f:0f).build());
            session.setActive(wanted);
        }
    }
    private void fit(){
        if(!ready||media==null)return;
        int w=video.getWidth(),h=video.getHeight(),vw=media.getVideoWidth(),vh=media.getVideoHeight();
        if(w<=0||h<=0||vw<=0||vh<=0)return;
        float scale=Math.min(w/(float)vw,h/(float)vh);
        Matrix transform=new Matrix();
        transform.setScale(vw*scale/w,vh*scale/h,w/2f,h/2f);
        video.setTransform(transform);
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){
        if(closed)return;
        try{
            if(file!=null&&(!OfflineFiles.has(getContext(),id)||!file.getCanonicalFile().equals(OfflineFiles.file(getContext(),id).getCanonicalFile()))){
                fail();return;
            }
            loading.setVisibility(VISIBLE);seek.setEnabled(false);
            output=new Surface(texture);
            media=new MediaPlayer();media.setAudioAttributes(attrs);media.setSurface(output);
            if(file==null)media.setDataSource(OpenFilm.SOURCE);
            else try(FileInputStream input=new FileInputStream(file)){media.setDataSource(input.getFD());}
            media.setOnVideoSizeChangedListener((p,x,y)->{if(media==p)fit();});
            media.setOnErrorListener((p,what,extra)->{if(media==p)fail();return true;});
            media.setOnSeekCompleteListener(p->{if(media==p)seeking=false;});
            media.setOnCompletionListener(p->{
                if(media!=p)return;
                position=0;seeking=false;wanted=false;stopFocus();save();display(0);reflectState();
            });
            media.setOnPreparedListener(p->{
                if(media!=p||closed)return;
                ready=true;loading.setVisibility(GONE);duration=p.getDuration();
                if(duration<=0){fail();return;}
                seek.setMax(duration);seek.setEnabled(true);fit();
                if(position>=duration)position=0;
                if(position>0)jump(position);else display(0);
                if(wanted)play();
            });
            media.prepareAsync();
        }catch(IOException|RuntimeException e){fail();}
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h){fit();}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture){}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){
        pause();clearMedia();return true;
    }
    private int readPosition(){
        if(ready&&!seeking)try{return Math.max(0,media.getCurrentPosition());}catch(IllegalStateException ignored){}
        return position;
    }
    private void save(){
        savedAt=SystemClock.elapsedRealtime();
        resume.edit().putString(id+".stamp",stamp).putInt(id,position).apply();
    }
    private void jump(int ms){
        if(!ready||closed)return;
        try{
            position=Math.max(0,Math.min(duration-1,ms));seeking=true;
            media.seekTo(position,MediaPlayer.SEEK_CLOSEST);
            display(position);showBar();save();
        }catch(IllegalStateException e){fail();}
    }
    void play(){
        if(closed)return;
        wanted=true;
        if(!ready){reflectState();return;}
        try{
            if(!focused&&audio!=null){
                focused=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                if(!focused){wanted=false;reflectState();return;}
            }
            if(session==null){
                session=new MediaSession(getContext(),"MinaFlixLocal");
                session.setCallback(new MediaSession.Callback(){
                    @Override public void onPlay(){play();}
                    @Override public void onPause(){pause();}
                    @Override public void onSeekTo(long ms){jump((int)ms);}
                    @Override public void onStop(){pause();}
                });
            }
            media.start();reflectState();
            removeCallbacks(update);post(update);
        }catch(RuntimeException e){fail();}
    }
    private void stopFocus(){
        removeCallbacks(update);removeCallbacks(hide);
        if(focused){focused=false;audio.abandonAudioFocusRequest(focus);}
    }
    void pause(){
        if(closed)return;
        if(ready&&wanted){
            position=readPosition();
            try{media.pause();}catch(IllegalStateException ignored){}
            save();
        }
        wanted=false;stopFocus();reflectState();
    }
    private void clearMedia(){
        ready=false;seeking=false;
        if(media!=null){media.release();media=null;}
        if(output!=null){output.release();output=null;}
        if(session!=null){session.release();session=null;}
    }
    void release(){
        if(closed)return;
        pause();closed=true;clearMedia();
    }
    private void fail(){
        if(closed)return;
        ready=false;release();loading.setVisibility(GONE);onError.run();
    }
}
