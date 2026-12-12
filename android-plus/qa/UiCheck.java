import android.app.Activity;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import org.robolectric.Shadows;

import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class UiCheck {

    public final View root;
    public UiCheck(Activity a) {

        this.root=a.getWindow().getDecorView();
        tick();
    }
    public void tick(){
        try{ Thread.sleep(100); }catch(InterruptedException ex){throw new RuntimeException(ex);}
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500,TimeUnit.MILLISECONDS);
    }
    private String label(View v) {
        String s=(v.getContentDescription()!=null)?v.getContentDescription().toString():"";
        if(v instanceof TextView) {
            TextView t=(TextView)v;
            if(t.getText().length()>0)s+=(" "+t.getText());
            else if(t.getHint()!=null)s+=(" [" + t.getHint()+"]");
        }
        return s.trim();
    }
    private void collect(View v,List<View> all){
        if(!v.isShown())return;
        all.add(v);
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),all);
        }
    }
    public List<View> views(){
        List<View> all=new ArrayList<>();
        collect(root,all);return all;
    }
    public void dump(String name) throws Exception {
        try(PrintWriter out=new PrintWriter(new File("screens/"+name+".txt"),"UTF-8")) {
            for (View v:views()){
                int[] pos=new int[2];v.getLocationOnScreen(pos);
                String caption=label(v);
                if(!caption.isEmpty()||v.isClickable()||v instanceof EditText) {
                    out.printf(Locale.US,"%s %4d,%4d %4dx%4d %s %s%n",v.isClickable()?"*":" ",pos[0],pos[1],v.getWidth(),v.getHeight(),v.getClass().getSimpleName(),caption);
                }
            }
        }
    }
    public void capture(String name) throws Exception {
        tick();
        int missing=0;
        for(int idx=0;idx<12;idx++){
            missing=0;
            for(View v:views()){
                if (v instanceof android.widget.ImageView && v.getClass().getSimpleName().equals("Art")
                        && ((android.widget.ImageView)v).getDrawable()==null
                        && v.getGlobalVisibleRect(new android.graphics.Rect()))missing++;
            }
            if(missing==0)break;
            tick();
        }
        if(missing>0)System.out.println("WARN: "+name+" unresolved visible artwork: "+missing);
        dump(name);
        Bitmap bitmap=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        root.draw(canvas);
        try(FileOutputStream out=new FileOutputStream("screens/"+name+".png")){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        bitmap.recycle();
        System.out.println("Rendered "+name+" ("+root.getWidth()+"x"+root.getHeight()+")");
    }
    public EditText edit(){
        for(View v:views())if(v instanceof EditText)return (EditText)v;
        throw new AssertionError("No EditText visible");
    }
    public View find(String needle,boolean last) {
        View found=null;
        for(View v:views()) {
            if(label(v).contains(needle)){
                found=v;
                if(!last)break;
            }
        }
        return found;
    }
    public void press(View v) {
        assertNotNull(v);
        while(v!=null&&!v.isClickable())v=v.getParent() instanceof View?(View)v.getParent():null;
        assertNotNull("No clickable ancestor",v);
        assertTrue(v.isEnabled());
        assertTrue(v.performClick());
        tick();
    }
    public void click(String s,boolean last) {
        View v=find(s,last);
        assertNotNull("No visible label "+s,v);
        press(v);
        System.out.println("Activated "+s);
    }
}
