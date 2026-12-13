package com.minaflix.updatable;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** A deterministic, locally drawn cover for a title without an image. */
final class TypeCover extends View {
    private static final int[][] PALETTES={
        {0xff421431,0xffac3350,0xffffbc78},
        {0xff122948,0xff197482,0xffffdc99},
        {0xff391740,0xff724caa,0xfff3acbd},
        {0xff1a2147,0xff475f9c,0xffa6f4fa},
        {0xff511b19,0xffa54722,0xffffce80},
        {0xff17283d,0xff78486b,0xfff8caa3},
        {0xff11332e,0xff1f7563,0xffdbef94},
        {0xff312449,0xff983560,0xffffa292}
    };
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path[] hills={new Path(),new Path(),new Path()};
    private final String title;
    private final int seed;
    private final int[] colors;
    private Shader sky,light;
    private StaticLayout lines;
    private float sunX,sunY,radius;

    TypeCover(Context context,String id,String title,Typeface font){
        super(context);
        this.title=title;
        int hash=id.hashCode()*0x9e3779b9;
        seed=(hash^(hash>>>16))&0x7fffffff;
        colors=PALETTES[seed%PALETTES.length];
        text.setTypeface(font);
        text.setColor(0xfffff9f1);
        setContentDescription(title);
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        if(w<2||h<2)return;
        sunX=w*(.25f+((seed>>>5)&63)/126f);
        sunY=h*.133f;
        radius=Math.min(w*.092f,h*.059f);
        sky=new LinearGradient(0,0,0,h,
                new int[]{colors[1],colors[0],colors[0],colors[1],0xff10101e},
                new float[]{0,.30f,.54f,.76f,1},Shader.TileMode.CLAMP);
        light=new RadialGradient(sunX,sunY,5*radius,
                (colors[2]&0xffffff)|0x99000000,colors[2]&0xffffff,Shader.TileMode.CLAMP);
        for(int j=0;j<hills.length;j++){
            Path p=hills[j];p.rewind();
            float base=h*(.73f+.055f*j),phase=(seed>>>(j*5))&31;
            p.moveTo(0,h);
            for(int i=0;i<=20;i++){
                float y=base+h*(float)(.045*Math.sin(.23*i+phase)+.016*Math.sin(.86*i-phase));
                p.lineTo(w*i/20f,y);
            }
            p.lineTo(w,h);p.close();
        }
        int width=Math.max(1,(int)(w*.87f));
        text.setShadowLayer(Math.max(1f,w*.025f),0,w*.009f,0x99000000);
        // Balance short lines first, shrinking longer titles before applying ellipsis.
        float size=Math.min(w*.195f,h*.159f);
        for(int step=0;step<=8;step++){
            text.setTextSize(Math.max(1f,size));
            StaticLayout.Builder builder=StaticLayout.Builder.obtain(title,0,title.length(),text,width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                    .setIncludePad(false);
            if(step==8)builder.setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END);
            lines=builder.build();
            if(lines.getLineCount()<=4&&lines.getHeight()<=h*.415f)break;
            size*=.89f;
        }
    }

    @Override protected void onDraw(Canvas canvas){
        if(lines==null)return;
        int w=getWidth(),h=getHeight();
        brush.setShader(sky);canvas.drawRect(0,0,w,h,brush);
        brush.setShader(light);canvas.drawRect(0,0,w,h,brush);
        brush.setShader(null);brush.setColor(colors[2]);canvas.drawCircle(sunX,sunY,radius,brush);
        for(int i=0;i<hills.length;i++){
            brush.setColor(i==0?0x79201131:i==1?0xa5121325:0xff0f101c);
            canvas.drawPath(hills[i],brush);
        }
        canvas.save();
        canvas.translate(w*.5f,h*.425f);
        float fit=Math.min(1f,h*.415f/Math.max(1,lines.getHeight()));
        canvas.scale(fit,fit);
        canvas.translate(-lines.getWidth()*.5f,-lines.getHeight()*.5f);
        lines.draw(canvas);
        canvas.restore();
    }
}
