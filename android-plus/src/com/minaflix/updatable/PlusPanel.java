package com.minaflix.updatable;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Locale;
import java.util.function.Consumer;

/** The panel only presents Plus actions. Its service owns the overlay window. */
final class PlusPanel {
    private static final int FULL=-1, WRAP=-2, WHITE=Kit.WHITE, ROSE=0xffff879d, MINT=0xff81ebc6;
    private final Context c;
    private final Consumer<String> dispatch;
    private final Typeface bold,medium,brand;

    PlusPanel(Context themed,Consumer<String> dispatch){
        c=themed;this.dispatch=dispatch;
        bold=Typeface.createFromAsset(c.getAssets(),"fonts/Tajawal-Bold.ttf");
        medium=Typeface.createFromAsset(c.getAssets(),"fonts/Tajawal-Medium.ttf");
        brand=Typeface.createFromAsset(c.getAssets(),"fonts/display.ttf");
    }
    private int dp(int n){return n<=0?n:Math.round(n*c.getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private LinearLayout box(boolean vertical){
        LinearLayout l=new LinearLayout(c);l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER);return l;
    }
    private <T extends View> T add(LinearLayout parent,T child,int width,int height){
        parent.addView(child,new LinearLayout.LayoutParams(dp(width),dp(height),width==0?1:0));return child;
    }
    private void space(LinearLayout l,int n){add(l,new Space(c),n,n);}
    private TextView text(String s,int sp,int color){
        TextView t=new TextView(c);t.setText(s);t.setTypeface(bold);t.setTextColor(color);
        t.setGravity(Gravity.CENTER);t.setMaxLines(1);t.setIncludeFontPadding(false);
        t.setAutoSizeTextTypeUniformWithConfiguration(11,sp,1,TypedValue.COMPLEX_UNIT_SP);return t;
    }
    private void action(View v,String label,Runnable run){
        v.setContentDescription(label);v.setFocusable(true);v.setOnClickListener(x->run.run());
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x39ffffff),null,shape(WHITE,13)));
    }

    View bubble(){
        FrameLayout f=new FrameLayout(c){
            @Override protected void onMeasure(int w,int h){
                int side=MeasureSpec.makeMeasureSpec(dp(54),MeasureSpec.EXACTLY);super.onMeasure(side,side);
            }
        };
        GradientDrawable ring=shape(0xff100f18,27);ring.setStroke(dp(1),0xfffb5370);f.setBackground(ring);
        GradientDrawable red=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffff3659,0xffc40835});
        red.setShape(GradientDrawable.OVAL);
        FrameLayout disc=new FrameLayout(c);disc.setBackground(red);
        disc.addView(new Kit.Glyph(c,"plus",WHITE),new FrameLayout.LayoutParams(dp(34),dp(34),Gravity.CENTER));
        f.addView(disc,new FrameLayout.LayoutParams(dp(46),dp(46),Gravity.CENTER));
        f.setContentDescription("فتح قائمة Plus");f.setFocusable(true);
        f.setForeground(new RippleDrawable(ColorStateList.valueOf(0x51ffffff),null,shape(WHITE,27)));
        return f;
    }

    View menu(){
        LinearLayout root=box(true);root.setPadding(dp(12),dp(4),dp(12),dp(10));
        GradientDrawable bg=shape(0xff101018,23);bg.setStroke(dp(1),0xff464654);root.setBackground(bg);
        LinearLayout header=add(root,box(false),FULL,50);
        add(header,new Kit.Glyph(c,"plus",Kit.RED),21,21);space(header,4);
        TextView name=add(header,text("MINAFLIX",25,WHITE),0,34);
        name.setTypeface(brand);name.setLetterSpacing(.035f);name.setGravity(Gravity.CENTER_VERTICAL|Gravity.RIGHT);
        LinearLayout close=add(header,box(false),48,48);
        add(close,new Kit.Glyph(c,"left",Kit.MUTED),22,22).setRotation(-90);
        action(close,"تصغير القائمة",()->dispatch.accept("collapse"));

        // Keep collapse and stop reachable even when the phone is sideways.
        ScrollView scroll=new ScrollView(c);scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(FULL,WRAP,1));
        LinearLayout content=box(true);scroll.addView(content,new ScrollView.LayoutParams(FULL,WRAP));
        timer(content);space(content,9);
        LinearLayout a=add(content,box(false),FULL,70);
        tile(a,"قوائمي","save",ROSE,"lists");space(a,7);
        tile(a,"بيانات الفيلم","search",0xffc1b2ff,"search");
        space(content,7);
        LinearLayout b=add(content,box(false),FULL,70);
        tile(b,"فحص التشغيل","settings",MINT,"check");space(b,7);
        tile(b,"تنزيلات Netflix","offline",0xff9ecaff,"downloads");
        space(root,10);
        LinearLayout stop=add(root,box(false),FULL,48);stop.setBackground(shape(0xff361c29,13));
        add(stop,new Kit.Glyph(c,"close",ROSE),18,18);space(stop,6);
        add(stop,text("إيقاف الزر",16,0xffffb2be),WRAP,32);
        action(stop,"إيقاف الزر",()->dispatch.accept("stop"));
        return root;
    }
    private void tile(LinearLayout parent,String label,String icon,int color,String key){
        LinearLayout v=add(parent,box(true),0,FULL);v.setBackground(shape(0xff20202d,14));
        add(v,new Kit.Glyph(c,icon,color),23,23);space(v,5);
        TextView title=add(v,text(label,15,WHITE),FULL,23);title.setPadding(dp(4),0,dp(4),0);
        action(v,label,()->dispatch.accept(key));
    }
    private void timer(LinearLayout content){
        boolean running=SleepTimer.active(c),precise=SleepTimer.precise(c);
        LinearLayout card=add(content,box(true),FULL,WRAP);
        card.setBackground(shape(0xff1c1c29,15));card.setPadding(dp(8),dp(3),dp(8),dp(8));
        LinearLayout head=add(card,box(false),FULL,53);space(head,4);
        add(head,new Kit.Glyph(c,"clock",running?MINT:0xffffce87),22,22);space(head,9);
        LinearLayout labels=add(head,box(true),0,FULL);
        TextView title=add(labels,text("مؤقت النوم",16,WHITE),FULL,23);
        TextView hint=add(labels,text(precise?"اختار المدة بالدقايق":"مدة تقريبية بالدقايق",13,Kit.MUTED),FULL,20);
        title.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        hint.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);hint.setTypeface(medium);
        add(head,new Kit.Glyph(c,"left",Kit.MUTED),18,18);
        action(head,"مؤقت النوم",()->dispatch.accept("timer"));
        if(running){
            hint.setText("المؤقت شغّال");hint.setTextColor(MINT);
            Runnable clock=new Runnable(){
                @Override public void run(){
                    if(!hint.isAttachedToWindow())return;
                    if(!SleepTimer.active(c)){dispatch.accept("refresh");return;}
                    long s=(SleepTimer.remaining(c)+999)/1000;
                    hint.setText(s==0?"في انتظار أندرويد":(precise?"متبقّي ":"متبقّي حوالي ")+
                            String.format(Locale.US,"%02d:%02d",s/60,s%60));
                    hint.postDelayed(this,1000);
                }
            };
            hint.post(clock);
            TextView cancel=add(card,text("إلغاء المؤقت",15,WHITE),FULL,48);
            cancel.setBackground(shape(0xff333346,11));
            action(cancel,"إلغاء المؤقت",()->{SleepTimer.cancel(c);dispatch.accept("refresh");});
        }else{
            LinearLayout choices=add(card,box(false),FULL,48);
            for(int n:new int[]{15,30,45,60}){
                if(n!=15)space(choices,5);
                TextView chip=add(choices,text(n+" د",15,WHITE),0,FULL);
                chip.setBackground(shape(0xff333346,11));
                action(chip,n+" دقيقة",()->{
                    if(SleepTimer.start(c,n))dispatch.accept("refresh");
                    else{hint.setTextColor(ROSE);hint.setText("تعذّر بدء المؤقت");}
                });
            }
        }
    }
}
