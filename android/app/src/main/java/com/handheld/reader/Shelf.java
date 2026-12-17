package com.handheld.reader;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;
import static com.handheld.reader.MainActivity.*;

final class Shelf {
    final MainActivity a;
    final String[] filters={"全部","在读","TXT","EPUB","PDF","漫画","MOBI"};
    final ArrayList<File> visible=new ArrayList<>();
    int filter;
    File selected;
    GridView grid;
    TextView hint;
    FrameLayout details;
    int dp(int n) { return a.dp(n); }
    Shelf(MainActivity owner) { a=owner; }

    TextView chip(Context c,String title,boolean accent,Runnable action) {
        Palette ui=a.ui;
        TextView v=a.label(c,title,14,accent?ui.bg:ui.ink);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(a.heading());
        v.setFocusable(true);
        v.setOnClickListener(x->action.run());
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},a.surface(accent?ui.muted:ui.bg,ui.accent));
        states.addState(new int[]{android.R.attr.state_focused},a.surface(accent?ui.ink:ui.focus,accent?ui.muted:ui.accent));
        states.addState(new int[]{},a.surface(accent?ui.accent:ui.panel,accent?ui.accent:ui.border));
        v.setBackground(states);
        return v;
    }
    void show() {
        boolean returning=a.root.getChildCount()>0;
        a.root.setForeground(null);
        a.root.removeAllViews();
        File[] files=a.folder.listFiles(f->f.isFile() && !f.getName().endsWith(".part"));
        visible.clear();
        if(files!=null) for(File f:files) {
            String format=Cover.format(f);
            if(filter==0 || (filter==1 && a.prefs.contains("pos"+f.getName())) || filters[filter].equals(format)
                || (filter==5 && (format.equals("CBZ") || format.equals("ZIP")))) visible.add(f);
        }
        visible.sort((left,right)->{
            boolean history=Cover.sample(left)<0 || Cover.sample(right)<0 || a.prefs.contains("pos"+left.getName()) || a.prefs.contains("pos"+right.getName());
            boolean l=Cover.sample(left)<0 || a.prefs.contains("pos"+left.getName()); boolean r=Cover.sample(right)<0 || a.prefs.contains("pos"+right.getName()); if(l!=r) return l?-1:1; if(history) return Long.compare(right.lastModified(),left.lastModified());
            if(Cover.sample(left)>=0 && Cover.sample(right)>=0) return Integer.compare(Cover.sample(left),Cover.sample(right));
            return Long.compare(right.lastModified(),left.lastModified());
        });
        selected=visible.isEmpty()?null:visible.get(0);
        LinearLayout base=a.box(a,true);
        Palette ui=a.ui;
        if(ui.gb) base.setBackgroundColor(ui.bg);
        else base.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff1b263a,ui.bg,0xff111621}));
        a.root.addView(base);
        int sw=a.getResources().getConfiguration().screenWidthDp;
        int sh=a.getResources().getConfiguration().screenHeightDp;
        boolean compact=sh<360;
        int pad=sw<460 || compact?14:26;
        int barHeight=compact?42:50;
        int footHeight=compact?30:38;
        base.setPadding(dp(pad),dp(8),dp(pad),0);
        LinearLayout bar=a.box(a,false);
        TextView logo=a.label(a,"掌上书架",sw<400?18:24,ui.ink);
        logo.setTypeface(a.heading());
        logo.setLetterSpacing(.05f);
        bar.addView(logo,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
        bar.addView(chip(a,"手柄设置",false,a::bindings),dp(86),dp(36));
        bar.addView(new View(a),dp(10),1);
        bar.addView(chip(a,"＋ 导入",true,a::pick),dp(88),dp(36));
        base.addView(bar,MATCH_PARENT,dp(barHeight));
        HorizontalScrollView rail=new HorizontalScrollView(a);
        rail.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs=a.box(a,false);
        for(int n=0;n<filters.length;n++) {
            final int index=n;
            TextView tab=a.label(a,filters[n],14,filter==n?ui.accent:ui.muted);
            tab.setGravity(Gravity.CENTER);
            tab.setTypeface(a.heading());
            tab.setFocusable(true);
            StateListDrawable state=new StateListDrawable();
            state.addState(new int[]{android.R.attr.state_focused},a.surface(ui.gb?ui.panel:0xff354058,ui.accent));
            state.addState(new int[]{},a.surface(filter==n?ui.focus:0,0));
            tab.setBackground(state);
            tab.setOnClickListener(v->{ filter=index; show(); });
            tabs.addView(tab,dp(66),dp(34));
            if(filter==n) rail.post(()->rail.scrollTo(Math.max(0,tab.getRight()-rail.getWidth()),0));
        }
        rail.addView(tabs);
        base.addView(rail,MATCH_PARENT,dp(40));
        // Reserve the filter rail, grid padding, frame, both captions and rounding space.
        int coverHeight=sh-8-barHeight-40-footHeight-14-10-30-18-6;
        int maxCoverWidth=Math.max(1,coverHeight*2/3);
        int columns=Math.max(2,(sw-2*pad)/Math.min(150,Math.max(110,maxCoverWidth)));
        int width=Math.min(178,(sw-2*pad)/columns-20);
        int coverWidth=Math.min(width,maxCoverWidth);
        grid=new GridView(a);
        grid.setNumColumns(columns);
        grid.setSelector(new ColorDrawable(0));
        grid.setPadding(0,dp(8),0,dp(6));
        grid.setVerticalSpacing(dp(12));
        grid.setAdapter(new BaseAdapter(){
            public int getCount(){ return visible.size(); }
            public Object getItem(int i){ return visible.get(i); }
            public long getItemId(int i){ return i; }
            public View getView(int i,View old,ViewGroup parent){
                File file=visible.get(i);
                LinearLayout card=a.box(a,true);
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                FrameLayout frame=new FrameLayout(a);
                frame.setPadding(dp(5),dp(5),dp(5),dp(5));
                frame.addView(new Cover(a,a,file));
                card.addView(frame,dp(coverWidth+10),dp(coverWidth*3/2+10));
                TextView title=a.label(a,Cover.title(file),16,ui.ink);
                title.setTypeface(a.heading());
                title.setGravity(Gravity.CENTER);
                card.addView(title,dp(width),dp(30));
                String state=a.prefs.contains("pos"+file.getName())?a.value("percent"+file.getName())+"%":"未读";
                TextView meta=a.label(a,Cover.format(file)+"   ·   "+state,12,ui.muted);
                meta.setGravity(Gravity.CENTER);
                card.addView(meta,MATCH_PARENT,dp(18));
                card.setTag(file);
                highlight(card);
                return card;
            }
        });
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p) {}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id) {
                if(p==grid && i>=0 && i<visible.size()) choose(visible.get(i));
            }
        });
        grid.setOnItemClickListener((p,v,i,id)->{ choose(visible.get(i)); a.open(selected); });
        grid.setOnItemLongClickListener((p,v,i,id)->{ a.remove(visible.get(i)); return true; });
        if(visible.isEmpty()) {
            TextView empty=a.label(a,"这里还没有书籍",18,ui.muted);
            empty.setGravity(Gravity.CENTER);
            base.addView(empty,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        } else base.addView(grid,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        View rule=new View(a);
        rule.setBackgroundColor(ui.gb?ui.border:0x22ffffff);
        base.addView(rule,MATCH_PARENT,1);
        LinearLayout foot=a.box(a,false);
        hint=a.label(a,"",13,ui.muted);
        foot.addView(hint,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
        foot.addView(a.label(a,sw>490?"LB / RB  分类       X  详情       A  阅读":"X  详情    A  阅读",13,ui.accent));
        base.addView(foot,MATCH_PARENT,dp(footHeight));
        if(!visible.isEmpty()) grid.requestFocus();
        choose(selected);
        if(returning) a.enter(base,-1);
    }
    void highlight(LinearLayout card) {
        boolean active=card.getTag().equals(selected);
        card.getChildAt(0).setBackground(active?a.surface(a.ui.focus,a.ui.accent):null);
        ((TextView)card.getChildAt(1)).setTextColor(active?a.ui.accent:a.ui.ink);
    }
    void choose(File file) {
        selected=file;
        for(int i=0;i<grid.getChildCount();i++) highlight((LinearLayout)grid.getChildAt(i));
        hint.setText(visible.size()+" 本"+(file==null?"":"     /     "+Cover.title(file)));
        if(details!=null) {
            boolean changed=details.getChildCount()>0 && !Objects.equals(details.getTag(),file);
            details.setTag(file);
            details.removeAllViews();
            details.addView(detailView(details.getContext()));
            if(changed) a.enter(details.getChildAt(0),1);
        }
    }
    View detailView(Context c) {
        LinearLayout panel=a.box(c,true);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(22),dp(12),dp(22),dp(12));
        File file=selected;
        Palette ui=a.ui;
        panel.setBackgroundColor(ui.bg);
        if(file==null) {
            panel.addView(chip(c,"＋ 导入书籍",true,a::pick),MATCH_PARENT,dp(50));
            return panel;
        }
        int accent=ui.gb?ui.accent:Cover.COLORS[Cover.style(file)];
        if(!ui.gb) panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.argb(255,Color.red(accent)/4,Color.green(accent)/4,Color.blue(accent)/4),ui.bg,ui.bg}));
        int size=Math.min(154,Math.max(80,c.getResources().getConfiguration().screenWidthDp/4));
        int sample=Cover.sample(file);
        LinearLayout row=a.box(c,false);
        row.addView(new Cover(a,c,file),dp(size),dp(size*3/2));
        LinearLayout info=a.box(c,true);
        info.setPadding(dp(18),0,0,0);
        info.addView(a.label(c,Cover.format(file)+"   /   "+android.text.format.Formatter.formatShortFileSize(c,file.length()),13,accent));
        TextView title=a.label(c,Cover.title(file),26,ui.ink);
        title.setTypeface(a.heading());
        title.setMaxLines(2);
        info.addView(title);
        if(sample>=0) {
            info.addView(a.label(c,Cover.AUTHORS[sample],15,ui.muted));
            TextView notes=a.label(c,Cover.NOTES[sample],14,ui.ink);
            notes.setMaxLines(4);
            notes.setLineSpacing(0,1.25f);
            notes.setPadding(0,dp(12),0,0);
            info.addView(notes);
        }
        row.addView(info,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        panel.addView(row,MATCH_PARENT,WRAP_CONTENT);
        LinearLayout actions=a.box(c,false);
        actions.setPadding(0,dp(20),0,0);
        boolean started=a.prefs.contains("pos"+file.getName());
        actions.addView(chip(c,started?"继续阅读   ·   "+a.value("percent"+file.getName())+"%":"开始阅读",true,()->a.open(file)),new LinearLayout.LayoutParams(0,dp(46),2));
        actions.addView(new View(c),dp(10),1);
        actions.addView(chip(c,"移除",false,()->a.remove(file)),new LinearLayout.LayoutParams(0,dp(46),1));
        panel.addView(actions,MATCH_PARENT,WRAP_CONTENT);
        ScrollView scroll=new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.addView(panel);
        return scroll;
    }
}
