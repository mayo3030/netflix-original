package com.minaflix.updatable;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A layered night landscape, rendered locally at the current panel size. */
final class Twilight extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final Random rnd=new Random();
    private final boolean night;
    Twilight(Context context,boolean night){
        super(context);this.night=night;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void band(Canvas c,int col,float... points){
        ink.setShader(null);ink.setColor(col);
        path.reset();path.moveTo(0,230);
        for(int i=0;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);
        path.lineTo(400,230);path.close();c.drawPath(path,ink);
    }
    @Override protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight(); if(w==0||h==0)return;
        c.save();c.scale(w/400f,h/230f);
        int[] colors=night?new int[]{0xff151334,0xff443776,0xffda5d85,0xff2c1c43}:
                new int[]{0xff17142f,0xff6b365c,0xfffb795e,0xff522344};
        ink.setShader(new LinearGradient(0,0,0,224,colors,new float[]{0,.46f,.81f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,400,230,ink);
        ink.setShader(new RadialGradient(61,158,176,0xaaff818d,0x00ff6b94,Shader.TileMode.CLAMP));c.drawRect(0,0,400,230,ink);
        ink.setShader(null);rnd.setSeed(157);
        for(int i=0;i<151;i++){
            float x=rnd.nextFloat()*400,y=rnd.nextFloat()*150;
            ink.setColor(Color.argb(55+rnd.nextInt(156),255,236,240));
            c.drawCircle(x,y,.35f+rnd.nextFloat()*.59f,ink);
        }
        c.save();c.translate(75,64);c.scale(400f*h/(230f*w),1);
        ink.setShader(new RadialGradient(0,0,58,0x78ffd0a6,0x00ffdde6,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,58,ink);ink.setShader(null);ink.setColor(0xffffefcd);
        path.reset();path.moveTo(-4,-23);path.cubicTo(-38,-15,-20,36,13,20);path.cubicTo(21,16,23,11,24,6);path.cubicTo(3,17,-15,-7,-4,-23);path.close();c.drawPath(path,ink);
        c.restore();
        band(c,0xff944062,0,138,26,131,40,138,71,123,103,139,132,130,188,154,223,146,236,132,246,136,280,120,305,137,340,133,367,117,400,109);
        band(c,0xff512653,0,126,12,129,62,152,99,144,132,161,182,158,222,140,254,152,301,139,333,149,364,135,400,144);
        band(c,0xff332048,0,155,39,166,103,156,160,178,222,172,253,162,306,172,335,143,358,151,400,127);
        band(c,0xff221736,0,140,45,158,87,169,115,168,188,192,240,184,301,168,355,176,400,145);
        ink.setColor(0xffffcf94);
        for(int i=0;i<105;i++){float x=rnd.nextFloat()*400;float y=192+2*rnd.nextFloat()-Math.abs(x-200)*.1f;c.drawCircle(x,y+rnd.nextFloat()*6,.45f+rnd.nextFloat()*.48f,ink);}
        band(c,0xff141425,0,168,46,176,98,188,138,202,189,208,280,197,316,191,357,171,400,167);
        for(int i=0;i<110;i++){
            float d=rnd.nextFloat()*133,x=i%2==0?d:400-d,base=175+d*.25f,height=(1f-d/154f)*(14+rnd.nextFloat()*44);
            ink.setColor(0xff141425);
            for(int k=0;k<4;k++){
                float y=base-height+k*height*.18f,s=height*(.09f+k*.027f);
                path.reset();path.moveTo(x,y);path.lineTo(x+s,y+height*.52f);path.lineTo(x-s,y+height*.52f);path.close();c.drawPath(path,ink);
            }
        }
        ink.setShader(new LinearGradient(0,196,0,230,0x00141425,0xff171721,Shader.TileMode.CLAMP));c.drawRect(0,196,400,230,ink);ink.setShader(null);c.restore();
    }
}
