package com.minaflix.updatable;
import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.content.Context;
import android.view.*;
import android.widget.*;
import android.text.*;
import android.util.LruCache;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

abstract class Kit extends Activity {
    static final int W=-1, H=-2, WHITE=0xfffafafa, MUTED=0xffb6b6c9, BASE=0xff0b0b12, PANEL=0xff1a1a25,
            INK=0xff101014, RED=0xffff2649, GRAY=0xff303136, CLEAR=0, LINE=0xff33333f;
    static final int MID=Gravity.CENTER_VERTICAL, CENTER=Gravity.CENTER, START=Gravity.START;
    Typeface display, medium, boldFace, heavy;
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    int screen(){return getResources().getConfiguration().screenWidthDp;}
    int clamp(int lo,int x,int hi){return Math.min(hi,Math.max(x,lo));}
    int px(int n){return n<0?n:dp(n);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void pad(View v,int l,int t,int r,int b){v.setPadding(dp(l),dp(t),dp(r),dp(b));}
    LinearLayout box(boolean vertical) {
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        v.setGravity(vertical?START:MID|START);
        return v;
    }
    LinearLayout col(){return box(true);}
    LinearLayout row(){return box(false);}
    FrameLayout frame(){return new FrameLayout(this);}
    <T extends View> T add(LinearLayout p,T v,int w,int h){return add(p,v,w,h,0);}
    <T extends View> T add(LinearLayout p,T v,int w,int h,float weight){
        p.addView(v,new LinearLayout.LayoutParams(px(w),px(h),weight));return v;
    }
    <T extends View> T put(FrameLayout p,T v,int w,int h,int gravity){
        p.addView(v,new FrameLayout.LayoutParams(px(w),px(h),gravity));return v;
    }
    View gap(LinearLayout p,int size){
        boolean vertical=p.getOrientation()==LinearLayout.VERTICAL;
        return add(p,new Space(this),vertical?1:size,vertical?size:1);
    }
    void flex(LinearLayout p){add(p,new Space(this),0,1,1);}
    TextView text(String label,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        t.setGravity(MID|START);t.setIncludeFontPadding(false);
        t.setTypeface(bold?(size>=18?heavy:boldFace):medium);
        return t;
    }
    TextView one(String s,int size,int color,boolean bold){
        TextView t=text(s,size,color,bold);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView brand(String s,int sp,int color){
        TextView t=one(s,sp,color,true);t.setTypeface(display);t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setLetterSpacing(.025f);t.setGravity(CENTER);return t;
    }
    GradientDrawable shape(int color,int radius,int border){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        if(border!=0)d.setStroke(Math.max(1,dp(.85f)),border);return d;
    }
    void clip(View v,int r){v.setBackground(shape(PANEL,r,0));v.setClipToOutline(true);}
    void act(View v,String tag,Runnable f){
        v.setContentDescription(tag);v.setFocusable(true);
        v.setOnClickListener(x->f.run());
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x38aaaaaf),null,shape(WHITE,10,0)));
    }
    View gradient(int top,int mid,int bottom) {
        View v=new View(this);v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,mid,bottom}));return v;
    }
    void toast(String m){Toast.makeText(this,m,Toast.LENGTH_SHORT).show();}
    Glyph glyph(String key,int color){return new Glyph(this,key,color);}
    LinearLayout button(String label,String icon,int fg,int bg,int radius,int size,Runnable run){
        LinearLayout v=row();v.setGravity(CENTER);pad(v,7,0);v.setBackground(shape(bg,radius,0));
        if(icon!=null){add(v,glyph(icon,fg),20,20);gap(v,5);}
        TextView t=one(label,size,fg,true);t.setGravity(CENTER);t.setAutoSizeTextTypeUniformWithConfiguration(11,Math.max(12,size),1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(v,t,H,W);act(v,label,run);
        return v;
    }
    FrameLayout iconButton(String icon,String label,int color,int bg,Runnable run){
        FrameLayout v=frame();if(bg!=0)v.setBackground(shape(bg,36,0));
        put(v,glyph(icon,color),24,24,CENTER);act(v,label,run);return v;
    }
    HorizontalScrollView strip(){
        HorizontalScrollView s=new HorizontalScrollView(this);
        s.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        s.setHorizontalScrollBarEnabled(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);return s;
    }
    Art image(String path,float focus){
        Art a=new Art(this);a.show(path,focus);return a;
    }
    static final class Art extends ImageView {
        private static final ExecutorService THREADS=Executors.newFixedThreadPool(3);
        private static final LruCache<String,Bitmap> MEMORY=new LruCache<String,Bitmap>(
                (int)Math.min(30*1024*1024,Runtime.getRuntime().maxMemory()/6)){
            @Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}
        };
        private volatile String key;private float focus=.5f;
        private volatile int version;
        private final Matrix transform=new Matrix();
        Art(Context c){super(c);setScaleType(ScaleType.MATRIX);setBackgroundColor(0xff1d1d24);}
        void show(String file,float focal){
            focus=focal;
            if(file.equals(key)&&getDrawable()!=null){adjust();return;}
            key=file;version++;setImageDrawable(null);if(isAttachedToWindow())load();
        }
        void load(){
            final String file=key;if(file==null)return;final int v=++version;
            Bitmap cached=MEMORY.get(file);
            if(cached!=null){finish(cached);return;}
            THREADS.execute(()->{
                if(version!=v)return;
                Bitmap b=MEMORY.get(file);
                if(b==null)try(InputStream stream=getContext().getAssets().open(file)){
                    BitmapFactory.Options opts=new BitmapFactory.Options();opts.inPreferredConfig=Bitmap.Config.RGB_565;
                    b=BitmapFactory.decodeStream(stream,null,opts);
                    if(b!=null)MEMORY.put(file,b);
                }catch(Exception ignored){}
                final Bitmap art=b;
                if(art!=null&&version==v)post(()->{if(isAttachedToWindow()&&version==v)finish(art);});
            });
        }
        void finish(Bitmap b){setImageBitmap(b);adjust();}
        private void adjust(){
            Drawable d=getDrawable();if(d==null||getWidth()<=0||getHeight()<=0)return;
            float scale=Math.max(getWidth()/(float)d.getIntrinsicWidth(),getHeight()/(float)d.getIntrinsicHeight());
            transform.setScale(scale,scale);
            transform.postTranslate((getWidth()-scale*d.getIntrinsicWidth())*focus,(getHeight()-scale*d.getIntrinsicHeight())*.23f);
            setImageMatrix(transform);
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){super.onSizeChanged(w,h,oldW,oldH);adjust();}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();load();}
        @Override protected void onDetachedFromWindow(){version++;setImageDrawable(null);super.onDetachedFromWindow();}
    }

    static final class Glyph extends View {
        String key; int color; final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);final Path p=new Path();
        Glyph(Context c,String k,int rgb){super(c);key=k;color=rgb;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void path(Canvas c,boolean filled,float...xy){
            p.reset();p.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);
            if(filled){p.close();pen.setStyle(Paint.Style.FILL);}c.drawPath(p,pen);pen.setStyle(Paint.Style.STROKE);
        }
        @Override protected void onDraw(Canvas c){
            c.save();c.scale(getWidth()/24f,getHeight()/24f);
            pen.setColor(color);pen.setStrokeWidth(1.95f);pen.setStyle(Paint.Style.STROKE);pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
            switch(key){
                case "more":for(int i=0;i<3;i++)c.drawCircle(5+7*i,12,1,pen);break;
                case "refresh":c.drawArc(new RectF(4,4,20,20),-42,283,false,pen);path(c,false,13,6,19,6,19,1);break;
                case "clock":c.drawCircle(12,12,9,pen);path(c,false,12,7,12,12,16,14);break;
                case "archive":path(c,false,2,4,22,4,22,9,2,9,2,4);path(c,false,4,10,4,20,20,20,20,10);path(c,false,10,13,14,13);break;
                case "pause":path(c,true,6,5,10,5,10,19,6,19);path(c,true,14,5,18,5,18,19,14,19);break;
                case "tiles":for(int j=0;j<4;j++){int x=(j%2)*10+3,y=(j/2)*10+3;c.drawRoundRect(x,y,x+7,y+7,2,2,pen);}break;
                case "homeActive":path(c,true,2,10,12,2,22,10,22,21,15,21,15,14,9,14,9,21,2,21);break;
                case "saveActive":path(c,true,5,3,19,3,19,21,12,16.8f,5,21);break;
                case "home":path(c,false,3,10,12,3,21,10,21,21,15,21,15,14,9,14,9,21,3,21,3,10);break;
                case "search":c.drawCircle(10.5f,10.5f,7.3f,pen);c.drawLine(16,16,21,21,pen);break;
                case "save":path(c,false,5,3,19,3,19,21,12,16.8f,5,21,5,3);break;
                case "offline":path(c,false,12,3,12,15);path(c,false,6.5f,10,12,15.5f,17.5f,10);path(c,false,4,16,4,20,20,20,20,16);break;
                case "share":c.drawCircle(6,12,2.8f,pen);c.drawCircle(18,5,2.8f,pen);c.drawCircle(18,19,2.8f,pen);path(c,false,9,10,15,6.5f);path(c,false,9,14,15,17.5f);break;
                case "back":path(c,false,9,5,16,12,9,19);break;
                case "left":path(c,false,15,5,8,12,15,19);break;
                case "pip":c.drawRoundRect(2,4,22,20,2,2,pen);pen.setStyle(Paint.Style.FILL);c.drawRoundRect(11,11,19,17,1,1,pen);break;
                case "play":path(c,true,5.4f,3.1f,21,12,5.4f,20.9f);break;
                case "plus":path(c,false,12,4,12,20);path(c,false,4,12,20,12);break;
                case "close":path(c,false,5,5,19,19);path(c,false,5,19,19,5);break;
                case "check":path(c,false,4,13,10,19,20,5);break;
                case "settings":path(c,false,3,7,7,7);path(c,false,13,7,21,7);c.drawCircle(10,7,3,pen);
                    path(c,false,3,17,11,17);path(c,false,17,17,21,17);c.drawCircle(14,17,3,pen);break;
                case "shuffle":path(c,false,3,6,7,6,17,18,21,18);path(c,false,3,18,7,18,10,14);path(c,false,14,10,17,6,21,6);path(c,false,18,3,21,6,18,9);path(c,false,18,15,21,18,18,21);break;
                case "info":c.drawCircle(12,12,9,pen);path(c,false,12,11,12,16);c.drawPoint(12,7.5f,pen);break;
                case "arrow":path(c,false,5,19,19,5,9,5);path(c,false,19,5,19,15);break;
            }c.restore();
        }
    }
}
