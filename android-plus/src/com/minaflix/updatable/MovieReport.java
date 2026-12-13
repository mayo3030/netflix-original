package com.minaflix.updatable;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Read-only snapshot. Names in the report are not unique and carry no Netflix title ID. */
public final class MovieReport extends Kit {
    private static final String SOURCE="https://about.netflix.com/en/news/what-we-watched-the-first-half-of-2026";
    private static final String[] FILTERS={"كل الأفلام","أقل من ٩٠ دقيقة","متاح عالميًا وقت التقرير","عنوان بالعربي"};
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final NumberFormat numbers=NumberFormat.getIntegerInstance(Locale.US);
    private final Results adapter=new Results();
    private List<Movie> all;
    private EditText search;
    private TextView status;
    private ListView list;
    private int filter,restore;
    private volatile int generation;

    private static final class Movie {
        final String title,date,searchKey;
        final boolean global,arabic;
        final int minutes,views;
        Movie(String line){
            String[] f=line.split("\t",-1);
            title=f[0];global=f[1].equals("1");date=f[2];
            minutes=Integer.parseInt(f[3]);views=Integer.parseInt(f[4]);
            searchKey=Routes.normalize(title);
            boolean found=false;
            for(int i=0;i<title.length();i++){
                char c=title.charAt(i);
                if(c>='ء'&&c<='ي'){found=true;break;}
            }
            arabic=found;
        }
        boolean matches(int filter,String[] words){
            if((filter==1&&minutes>=90)||(filter==2&&!global)||(filter==3&&!arabic))return false;
            for(String word:words)if(!searchKey.contains(word))return false;
            return true;
        }
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        medium=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Medium.ttf");
        boldFace=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Bold.ttf");
        heavy=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-ExtraBold.ttf");
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root=col();root.setBackgroundColor(BASE);root.setGravity(Gravity.CENTER_HORIZONTAL);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,in)->{
                Insets b=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
            });
        }
        LinearLayout body=add(root,col(),screen()>620?600:W,W);
        pad(body,16,0);
        LinearLayout head=add(body,row(),W,62);
        add(head,iconButton("back","رجوع",WHITE,PANEL,this::finish),44,44);gap(head,10);
        add(head,one("تقرير المشاهدة",21,WHITE,true),0,W,1);
        add(head,iconButton("info","مصدر التقرير",MUTED,CLEAR,this::about),44,44);
        TextView note=add(body,text("أفلام Netflix عالميًا  ·  يناير – يونيو ٢٠٢٦",15,MUTED,false),W,H);
        note.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        gap(body,10);
        LinearLayout tools=add(body,row(),W,49);
        search=new EditText(this);
        search.setSingleLine(true);search.setHint("ابحث باسم الفيلم");
        search.setTextSize(16);search.setTypeface(medium);search.setTextColor(WHITE);search.setHintTextColor(MUTED);
        search.setBackground(shape(PANEL,13,LINE));pad(search,12,0);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        search.setOnEditorActionListener((v,action,event)->{
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);return true;
        });
        add(tools,search,0,W,1);gap(tools,8);
        add(tools,iconButton("settings","تصفية التقرير",WHITE,PANEL,this::chooseFilter),48,48);
        status=add(body,text("جاري فتح التقرير…",14,0xff74deb0,true),W,H);
        pad(status,0,11);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        list=add(body,new ListView(this),W,0,1);
        list.setDivider(new ColorDrawable(LINE));list.setDividerHeight(dp(1));list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,i,id)->details(adapter.getItem(i)));
        setContentView(root);
        if(state!=null){
            filter=clamp(0,state.getInt("filter"),FILTERS.length-1);
            search.setText(state.getString("query",""));search.setSelection(search.length());
            restore=state.getInt("position",0);
        }
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence a,int i,int c,int d){}
            public void onTextChanged(CharSequence a,int i,int c,int d){}
            public void afterTextChanged(Editable s){restore=0;refresh();}
        });
        worker.execute(this::load);
    }
    private void load(){
        List<Movie> records=new ArrayList<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(getAssets().open("report.tsv"),"UTF-8"))){
            String line;
            while((line=reader.readLine())!=null){
                if(Thread.currentThread().isInterrupted())return;
                records.add(new Movie(line));
            }
            if(records.isEmpty())throw new IOException();
        }catch(IOException|RuntimeException ex){
            runOnUiThread(()->{if(alive())status.setText("تعذّر فتح التقرير. راجع إصدار التطبيق.");});
            return;
        }
        runOnUiThread(()->{if(alive()){all=records;refresh();}});
    }
    private boolean alive(){return !isFinishing()&&!isDestroyed()&&!worker.isShutdown();}
    private void refresh(){
        if(all==null||!alive())return;
        final int ticket=++generation,chosen=filter;
        String query=Routes.normalize(search.getText().toString());
        list.setEnabled(false);
        worker.execute(()->{
            if(ticket!=generation)return;
            String[] words=query.split(" ");
            List<Movie> hits=new ArrayList<>();
            for(Movie m:all){
                if(ticket!=generation)return;
                if(m.matches(chosen,words))hits.add(m);
            }
            runOnUiThread(()->{
                if(ticket!=generation||!alive())return;
                adapter.rows=hits;adapter.notifyDataSetChanged();list.setEnabled(true);
                if(!hits.isEmpty())list.setSelection(clamp(0,restore,hits.size()-1));
                restore=0;
                status.setText(FILTERS[chosen]+"  ·  "+(hits.isEmpty()?"مفيش نتائج مطابقة":numbers.format(hits.size())+" نتيجة"));
            });
        });
    }
    private void chooseFilter(){
        new AlertDialog.Builder(this).setTitle("تصفية التقرير").setSingleChoiceItems(FILTERS,filter,(d,i)->{
            filter=i;restore=0;refresh();d.dismiss();
        }).setNegativeButton("إلغاء",null).show();
    }
    private void openUrl(Uri uri){
        try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}
        catch(ActivityNotFoundException|SecurityException ex){toast("تعذّر فتح الرابط على الجهاز.");}
    }
    private void about(){
        new AlertDialog.Builder(this).setTitle("تقرير المشاهدة")
            .setMessage("بيانات قسم الأفلام في تقرير Netflix العالمي من يناير ليونيو ٢٠٢٦. بعض العناوين ليها نفس الاسم أو بتضم مجموعة أفلام. التوافر على حسابك دلوقتي بيختلف حسب البلد والاشتراك.\n\nتقدر تفتّش في التقرير أوفلاين. البحث على Netflix بيحتاج إنترنت.")
            .setPositiveButton("التقرير الأصلي",(d,i)->openUrl(Uri.parse(SOURCE))).setNegativeButton("رجوع",null).show();
    }
    private String stats(Movie m){
        return numbers.format(m.minutes)+" دقيقة   ·   "+numbers.format(m.views)+" مشاهدة";
    }
    private void details(Movie m){
        String query=m.title.split(" // ",2)[0];
        new AlertDialog.Builder(this).setTitle(m.title)
            .setMessage(stats(m)+(m.date.isEmpty()?"":"\nتاريخ الإصدار حسب التقرير  "+m.date)
                +"\n\nالبحث هيفتح Netflix بالاسم. الفيلم ممكن يكون غير متاح حاليًا.")
            .setPositiveButton("بحث على Netflix",(d,i)->openUrl(Uri.parse("https://www.netflix.com/search")
                    .buildUpon().appendQueryParameter("q",query).build()))
            .setNeutralButton("نسخ الاسم",(d,i)->{
                getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Netflix",query));
                if(Build.VERSION.SDK_INT<33)toast("تم نسخ الاسم.");
            }).setNegativeButton("رجوع",null).show();
    }
    private final class Results extends BaseAdapter {
        List<Movie> rows=Collections.emptyList();
        @Override public int getCount(){return rows.size();}
        @Override public Movie getItem(int i){return rows.get(i);}
        @Override public long getItemId(int i){return i;}
        @Override public View getView(int i,View old,ViewGroup parent){
            LinearLayout item=(LinearLayout)old;
            if(item==null){
                item=row();pad(item,1,12);
                LinearLayout meta=add(item,col(),0,H,1);
                TextView name=add(meta,text("",17,WHITE,true),W,H);
                name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
                TextView sub=add(meta,text("",14,MUTED,false),W,H);pad(sub,0,4,0,0);
                sub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                gap(item,10);add(item,glyph("search",MUTED),21,21);
                item.setTag(new TextView[]{name,sub});
            }
            TextView[] labels=(TextView[])item.getTag();
            Movie m=getItem(i);
            labels[0].setText(m.title);
            labels[1].setText(stats(m)+(m.date.isEmpty()?"":"   ·   "+m.date.substring(0,4)));
            return item;
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putString("query",search.getText().toString());state.putInt("filter",filter);
        state.putInt("position",list.getCount()==0?restore:list.getFirstVisiblePosition());
    }
    @Override protected void onDestroy(){generation++;worker.shutdownNow();super.onDestroy();}
}
