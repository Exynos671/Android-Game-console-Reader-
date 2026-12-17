package com.handheld.reader;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;
import static android.view.ViewGroup.LayoutParams.*;
import static com.handheld.reader.MainActivity.*;

/** Touch controls shared by the handheld panel and the main display drawer. */
final class Deck extends LinearLayout {
    final MainActivity a;
    final Context c;
    final Palette ui;
    final boolean drawer;
    final LinearLayout tabs,content;
    final TextView position,chapter;
    final SeekBar progress;
    TextView bookmark;
    int tab;
    int d(int n){ return Math.round(n*c.getResources().getDisplayMetrics().density); }
    Deck(MainActivity owner,Context context,boolean overlay,int selected){
        super(context);
        a=owner;
        ui=a.ui;
        c=context;
        drawer=overlay;
        setOrientation(VERTICAL);
        if(ui.gb) setBackgroundColor(ui.bg);
        else setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff202e45,ui.bg,ui.bg}));
        setPadding(d(18),d(10),d(18),d(8));
        LinearLayout head=a.box(c,false);
        head.addView(new Cover(a,c,a.current),d(38),d(57));
        LinearLayout info=a.box(c,true);
        info.setPadding(d(14),0,d(6),0);
        TextView title=a.label(c,Cover.title(a.current),19,ui.ink);
        title.setTypeface(a.heading());
        info.addView(title);
        chapter=a.label(c,"正在排版…",13,ui.muted);
        info.addView(chapter);
        head.addView(info,new LayoutParams(0,WRAP_CONTENT,1));
        head.addView(a.shelf.chip(c,drawer?"收起":"书架",false,drawer?a::closeDrawer:a::library),d(66),d(38));
        addView(head,MATCH_PARENT,d(65));
        LinearLayout track=a.box(c,false);
        progress=new SeekBar(c);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        progress.setThumbTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        position=a.label(c,"",13,ui.accent);
        track.addView(progress,new LayoutParams(0,d(42),1));
        track.addView(position);
        addView(track);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(user && !v.isPressed()) a.displayPage(n);
                if(user) position.setText((n+1)+" / "+(v.getMax()+1));
            }
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){ a.displayPage(v.getProgress()); }
        });
        tabs=a.box(c,false);
        addView(tabs,MATCH_PARENT,d(46));
        content=a.box(c,true);
        content.setGravity(Gravity.TOP);
        addView(content,new LayoutParams(MATCH_PARENT,0,1));
        select(selected);
    }
    void update(){
        if(a.pages==null) return;
        int index=Collections.binarySearch(a.book.anchors,a.anchor);
        if(index<0) index=Math.max(0,-index-2);
        chapter.setText(a.book.titles.get(index));
        if(!progress.isPressed()) {
            progress.setMax(a.pages.size()-1);
            progress.setProgress(a.page);
            position.setText((a.page+1)+" / "+a.pages.size());
        }
        if(bookmark!=null) bookmark.setText(a.isMarked()?"移除书签":"添加书签");
    }
    TextView action(LinearLayout row,String name,boolean accent,Runnable run){
        TextView v=a.shelf.chip(c,name,accent,run);
        LayoutParams lp=new LayoutParams(0,d(42),1);
        lp.setMargins(d(3),d(3),d(3),d(3));
        row.addView(v,lp);
        return v;
    }
    LinearLayout row(LinearLayout parent){
        LinearLayout group=a.box(c,false);
        parent.addView(group,MATCH_PARENT,d(50));
        return group;
    }
    void options(LinearLayout panel,String[] names,int active,IntConsumer callback){
        LinearLayout group=row(panel);
        for(int i=0;i<names.length;i++) {
            int choice=i;
            action(group,names[i],active==i,()->callback.accept(choice));
        }
    }
    void change(String key,int value){
        a.setting(key,value);
    }
    void select(int index){
        int direction=Integer.compare(index,tab);
        bookmark=null;
        int scrollY=direction==0 && content.getChildCount()>0 ? content.getChildAt(0).getScrollY() : 0;
        tab=index;
        if(!drawer) a.deckTab=index;
        tabs.removeAllViews();
        content.removeAllViews();
        String[] names={"阅读","目录","书签","排版","屏幕"};
        for(int i=0;i<names.length;i++) {
            int target=i;
            TextView button=action(tabs,names[i],false,()->select(target));
            button.setTextColor(i==tab?ui.accent:ui.muted);
            button.setTextSize(13);
            button.setOnFocusChangeListener((v,focused)->v.setBackgroundColor(focused?ui.focus:0));
            button.setBackgroundColor(0);
            if(i==tab) button.setPaintFlags(button.getPaintFlags()|Paint.UNDERLINE_TEXT_FLAG);
        }
        if(tab==1 || tab==2) entries();
        else {
            ScrollView scroll=new ScrollView(c);
            LinearLayout panel=a.box(c,true);
            scroll.addView(panel);
            content.addView(scroll,MATCH_PARENT,MATCH_PARENT);
            if(tab==0) controls(panel);
            if(tab==3) typography(panel);
            if(tab==4) screen(panel);
            if(scrollY>0) scroll.post(()->scroll.scrollTo(0,scrollY));
        }
        if(direction!=0 && isLaidOut()) a.enter(content,direction);
        update();
    }
    void entries(){
        if(a.pages==null) return;
        ArrayList<Integer> offsets=new ArrayList<>();
        ArrayList<String> labels=new ArrayList<>();
        if(tab==1) {
            offsets.addAll(a.book.anchors);
            labels.addAll(a.book.titles);
        } else {
            for(String item:a.marks()) offsets.add(Integer.parseInt(item));
            Collections.sort(offsets);
            for(int n:offsets) labels.add("第 "+(a.pages.page(n)+1)+" 页");
            if(offsets.isEmpty()) {
                content.addView(a.label(c,"还没有书签",16,ui.muted),MATCH_PARENT,d(64));
                return;
            }
        }
        ListView list=new ListView(c);
        list.setAdapter(new ArrayAdapter<String>(c,android.R.layout.simple_list_item_1,labels){
            public View getView(int i,View old,ViewGroup parent){
                TextView v=(TextView)super.getView(i,old,parent);
                v.setTextColor(ui.ink);
                if(ui.gb) v.setTypeface(a.pixel);
                v.setTextSize(16);
                v.setMaxLines(2);
                return v;
            }
        });
        list.setOnItemClickListener((parent,v,i,id)->{
            if(a.pages!=null) a.displayPage(a.pages.page(offsets.get(i)));
            if(drawer) a.closeDrawer();
            else select(0);
        });
        content.addView(list,MATCH_PARENT,MATCH_PARENT);
        int index=Collections.binarySearch(offsets,a.anchor);
        list.setSelection(index>=0?index:Math.max(0,-index-2));
    }
    void controls(LinearLayout panel){
        LinearLayout nav=row(panel);
        action(nav,"‹   上一页",false,()->a.turn(-1));
        action(nav,"下一页   ›",true,()->a.turn(1));
        LinearLayout tools=row(panel);
        bookmark=action(tools,"添加书签",false,a::mark);
        action(tools,"沉浸",false,()->change("hide",1-a.value("hide")));
        action(tools,"书架",false,a::library);
        panel.addView(a.label(c,"  阅读方式",13,ui.muted),MATCH_PARENT,d(30));
        options(panel,new String[]{"分页",a.book.text==null?"适宽条漫":"连续滚动","右翻漫画"},a.scrolling()?1:a.value("rtl")*2,n->{
            a.set("rtl",n==2?1:0);
            change(a.modeKey(),n==1?1:0);
        });
        LinearLayout sizing=row(panel);
        action(sizing,"－",false,()->resize(-2));
        TextView size=a.label(c,a.book.text==null?"图片缩放":"字号   "+a.get("size",19),15,ui.ink);
        size.setGravity(Gravity.CENTER);
        sizing.addView(size,new LayoutParams(0,d(42),1));
        action(sizing,"＋",false,()->resize(2));
        LinearLayout more=row(panel);
        action(more,"手柄设置",false,a::bindings);
        action(more,"切换主题",false,()->change("theme",(a.theme()+1)%THEMES.length));
    }
    void resize(int delta){
        if(a.book.text!=null) change("size",Math.max(12,Math.min(40,a.get("size",19)+delta)));
        else if(a.scrolling()) change("stripWidth",Math.max(40,Math.min(100,a.get("stripWidth",100)+delta*5)));
        else a.zoom(delta);
    }
    void typography(LinearLayout panel){
        LinearLayout themes=row(panel);
        for(int i=0;i<THEMES.length;i++) {
            int n=i;
            TextView swatch=action(themes,THEMES[i],false,()->change("theme",n));
            swatch.setTextSize(12);
            swatch.setTextColor(TEXT[i]);
            if(n==GB) swatch.setTypeface(a.pixel);
            int border=a.theme()==n?ui.accent:ui.gb?ui.border:0xff495163;
            swatch.setBackground(a.surface(PAPER[i],border));
            swatch.setOnFocusChangeListener((v,f)->v.setBackground(a.surface(PAPER[n],f?ui.ink:border)));
        }
        if(a.book.text!=null) {
            options(panel,new String[]{"衬线","无衬线","等宽","标题体","像素体"},a.fontIndex(),n->change("font",n));
            options(panel,new String[]{"紧凑行距","标准行距","宽松行距"},(a.get("spacing",14)-12)/2,n->change("spacing",12+n*2));
            options(panel,new String[]{"窄边距","标准边距","宽边距"},a.get("margin",16)==6?0:a.get("margin",16)==16?1:2,n->change("margin",new int[]{6,16,32}[n]));
        }
        options(panel,new String[]{"即时翻页","滑动翻页","淡入翻页"},a.get("animation",1),n->change("animation",n));
    }
    void displayModes(LinearLayout panel,int dual){
        LinearLayout modes=row(panel);
        action(modes,"下屏控制",dual==CONTROLS,()->change("dual",CONTROLS));
        action(modes,"下屏续页",dual==NEXT,()->change("dual",NEXT));
        action(modes,"单屏",dual==SINGLE,()->change("dual",SINGLE));
        LinearLayout reading=row(panel);
        action(reading,"NDS 等大",dual==MATCHED,()->{
            if(a.scrolling()) a.set(a.modeKey(),0);
            change("dual",MATCHED);
        });
        action(reading,"下屏插图",dual==PICTURES,()->{
            if(!a.book.hasIllustrations()) a.toast("打开带插图的 EPUB 后生效");
            change("dual",PICTURES);
        });
        if(a.second==null && dual!=SINGLE) {
            panel.addView(a.label(c,"  等待副屏连接，当前使用单屏",13,ui.muted),MATCH_PARENT,d(30));
        }
        if(a.preview!=null) {
            int scale=a.get("lowerScale",100);
            LinearLayout adjust=row(panel);
            action(adjust,"−",false,()->change("lowerScale",Math.max(70,scale-5)));
            action(adjust,"校准 "+scale+"%",scale!=100,()->change("lowerScale",100)).setTextSize(12);
            action(adjust,"＋",false,()->change("lowerScale",Math.min(130,scale+5)));
        }
    }
    void screen(LinearLayout panel){
        int dual=a.value("dual");
        boolean single=drawer && (a.second==null || dual==SINGLE);
        if(!single) displayModes(panel,dual);
        if(dual!=MATCHED || a.preview==null) options(panel,RATIOS,a.value("ratio"),n->change("ratio",n));
        panel.addView(a.label(c,"  屏幕亮度",13,ui.muted),MATCH_PARENT,d(30));
        options(panel,new String[]{"系统","25%","50%","75%","100%"},a.value("brightness")/25,n->change("brightness",n*25));
        panel.addView(a.label(c,"  色温",13,ui.muted),MATCH_PARENT,d(30));
        options(panel,new String[]{"原色","暖色","琥珀"},a.value("warm"),n->change("warm",n));
        LinearLayout tools=row(panel);
        action(tools,a.value("clock")==0?"隐藏时间电量":"显示时间电量",false,()->change("clock",1-a.value("clock")));
        action(tools,a.value("bezel")==0?"显示边框":"隐藏边框",false,()->change("bezel",1-a.value("bezel")));
        if(single) displayModes(panel,dual);
    }
}
