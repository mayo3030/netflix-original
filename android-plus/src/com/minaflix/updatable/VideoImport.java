package com.minaflix.updatable;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.lang.ref.WeakReference;

/** One foreground import. Keeps the same task across rotation, with no Activity held by the worker. */
final class VideoImport {
    interface Listener { void update(VideoImport job); }
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static WeakReference<Listener> screen=new WeakReference<>(null);
    static VideoImport current;
    final String id;
    volatile boolean cancelled;
    volatile long done,total=-1;
    boolean finished,success;
    private long last;
    final OpenFilm edition;
    private VideoImport(String id,OpenFilm edition){this.id=id;this.edition=edition;}

    static void attach(Listener target){screen=new WeakReference<>(target);}
    static void detach(Listener target){if(screen.get()==target)screen.clear();}
    static boolean busy(){return current!=null&&!current.finished;}
    static boolean importing(String id){return busy()&&current.id.equals(id);}

    static boolean begin(Context context,String id,Uri uri,String label){
        if(busy()||uri==null||!"content".equals(uri.getScheme())||!id.matches("[0-9]{6,11}"))return false;
        Context app=context.getApplicationContext();
        VideoImport job=new VideoImport(id,null);
        current=job;
        new Thread(()->job.copy(app,uri,label),"PlusOfflineCopy").start();
        return true;
    }
    static boolean download(Context context,OpenFilm film){
        if(busy()||film==null||OfflineFiles.has(context,OpenFilm.ID))return false;
        Context app=context.getApplicationContext();
        VideoImport job=new VideoImport(OpenFilm.ID,film);current=job;
        new Thread(()->job.copy(app,null,"Meridian"),"PlusOpenFilm").start();
        return true;
    }
    private void notifyScreen(){
        Listener target=screen.get();
        if(current==this&&target!=null)target.update(this);
    }
    private void copy(Context app,Uri source,String title){
        boolean ok=false;
        try{
            OfflineFiles.Progress progress=(bytes,length)->{
                done=bytes;total=length;
                long time=SystemClock.elapsedRealtime();
                if(time-last>180){last=time;ui.post(this::notifyScreen);}
                return !cancelled;
            };
            if(edition==null)OfflineFiles.save(app,id,source,progress);
            else OfflineFiles.stage(app,id,edition.download(),edition.length,progress,OfflineFiles::validateVideo);
            app.getSharedPreferences("local_plus",Context.MODE_PRIVATE).edit()
                .putString("video_label_"+id,title).putInt("open_height_"+id,edition==null?0:edition.height).apply();
            ok=true;
        }catch(InterruptedIOException stopped){/* Cancel is explicit. A socket timeout should offer retry. */}
        catch(IOException|RuntimeException invalid){/* The view provides a retry button without exposing document URIs. */}
        final boolean saved=ok;
        ui.post(()->{finished=true;success=saved;notifyScreen();});
    }
}
