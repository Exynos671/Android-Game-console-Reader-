package com.handheld.reader;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static android.view.KeyEvent.*;
import static android.view.ViewGroup.LayoutParams.*;

public class MainActivity extends Activity implements DisplayManager.DisplayListener {
    // Append new choices: existing installations store the numeric indices.
    static final int GB=5, PIXEL=4;
    static final int[] PAPER={0xff151a1c,0xff000000,0xfff4e5c5,0xfffaf9f5,0xffb9ca98,0xff142314};
    static final int[] TEXT={0xffd5dcde,0xffbfbfbf,0xff493821,0xff252627,0xff26391f,0xff88c070};
    static final String[] THEMES={"夜色","纯黑","暖纸","素白","复古绿","GB"};
    static final class Palette {
        final boolean gb;
        final int bg,panel,accent,ink,muted,focus,border;
        Palette(boolean gb) {
            this.gb=gb;
            bg=gb?PAPER[GB]:0xff0d121d;
            panel=gb?0xff213a21:0xff232e40;
            accent=gb?0xffc8ed91:0xffffc369;
            ink=gb?0xffb6e49a:0xfff6f5ee;
            muted=gb?TEXT[GB]:0xffaab6c9;
            focus=gb?0xff345434:0xff423422;
            border=gb?0xff578955:panel;
        }
    }
    static final Palette CLASSIC=new Palette(false), GAME_BOY=new Palette(true);
    Palette ui;
    Typeface pixel;
    static final int CONTROLS=0, NEXT=1, SINGLE=2, PICTURES=3, MATCHED=4;
    static final String[] RATIOS={"自动","16:9","3:2","4:3","1:1"};
    static final float[] ASPECT={0,16f/9,1.5f,4f/3,1};
    static final Typeface[] FONTS={Typeface.SERIF,Typeface.SANS_SERIF,Typeface.MONOSPACE,Typeface.create("sans-serif-condensed",Typeface.BOLD)};
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final ExecutorService layoutWorker=Executors.newSingleThreadExecutor();
    Future<?> pending;
    SharedPreferences prefs;
    File folder,current;
    Book book;
    Pages pages;
    int page,anchor,layoutId,areaW,areaH;
    volatile int renderId;
    FrameLayout root;
    Sheet sheet,preview;
    Gallery gallery;
    private boolean separated,matched;
    private int frameWidth,frameHeight;
    private float lowerScale=1;
    TextView footer;
    volatile Roll roll;
    int offset,deckTab;
    Deck deck,drawer;
    Dialog overlay;
    String modeKey(){ return "roll"+current.getName(); }
    boolean scrolling(){ return value(modeKey())==1; }
    // Restore from the top row, but keep the center page's anchor for bookmarks.
    int saveOffset(){
        if(roll==null || roll.getChildCount()==0) return anchor;
        int top=roll.topAnchor();
        String name=current.getName();
        prefs.edit().putInt("pos"+name,top).putInt("offset"+name,offset).apply();
        return top;
    }
    DisplayManager displays;
    Presentation second;
    FrameLayout secondRoot;
    boolean active,busy;
    final Shelf shelf=new Shelf(this);

    int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    int get(String key,int fallback) { return prefs.getInt(key,fallback); }
    int theme() { return get("theme",GB); }
    int fontIndex() { return get("font",ui.gb?PIXEL:0); }
    Typeface heading() { return ui.gb?pixel:Typeface.DEFAULT_BOLD; }
    int value(String key) { return get(key,0); }
    void set(String key,int n) { prefs.edit().putInt(key,n).apply(); }
    void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }
    LinearLayout box(Context c,boolean vertical) {
        LinearLayout row=new LinearLayout(c);
        row.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }
    TextView label(Context c,String text,int size,int color) {
        TextView v=new TextView(c);
        v.setText(text);
        v.setTextColor(color);
        v.setTextSize(size);
        if(ui.gb) v.setTypeface(pixel);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setMaxLines(1);
        return v;
    }
    GradientDrawable surface(int fill,int border) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(fill);
        if(!ui.gb) shape.setCornerRadius(dp(12));
        shape.setStroke(dp(2),border);
        return shape;
    }
    void focus(View v,Runnable action) {
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},surface(ui.gb?ui.bg:0xff345d50,ui.accent));
        states.addState(new int[]{android.R.attr.state_focused},surface(ui.gb?ui.focus:0xff27423b,ui.accent));
        states.addState(new int[]{},surface(ui.panel,ui.border));
        v.setBackground(states);
        v.setFocusable(true);
        v.setOnClickListener(x->action.run());
    }
    void button(LinearLayout row,String text,Runnable action) {
        TextView v=label(row.getContext(),text,15,ui.accent);
        v.setGravity(Gravity.CENTER);
        focus(v,action);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);
        lp.setMargins(dp(3),dp(3),dp(3),dp(3));
        row.addView(v,lp);
    }
    void immersive(Window w) {
        w.getDecorView().setSystemUiVisibility(5894);
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT>=33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::navigateBack);
        }
        prefs=getSharedPreferences("reader",MODE_PRIVATE);
        ui=theme()==GB?GAME_BOY:CLASSIC;
        try {
            pixel=Typeface.createFromAsset(getAssets(),"fusion-pixel-12px-monospaced-zh_hans.ttf");
        } catch (RuntimeException e) {
            pixel=Typeface.MONOSPACE;
            toast("像素字体加载失败，已使用系统等宽字体");
        }
        folder=new File(getFilesDir(),"shelf");
        folder.mkdirs();
        displays=getSystemService(DisplayManager.class);
        root=new FrameLayout(this);
        root.setBackgroundColor(ui.bg);
        root.setOnApplyWindowInsetsListener((v,i)->{
            if (Build.VERSION.SDK_INT>=28) {
                DisplayCutout cut=i.getDisplayCutout();
                if (cut!=null) v.setPadding(cut.getSafeInsetLeft(),cut.getSafeInsetTop(),cut.getSafeInsetRight(),cut.getSafeInsetBottom());
                else v.setPadding(0,0,0,0);
            }
            return i;
        });
        setContentView(root);
        immersive(getWindow());
        if (!prefs.getBoolean("illustrated",false)) {
            try {
                for (String name:Cover.SAMPLES) { if (prefs.getBoolean("seeded",false) && !name.equals("Cyber Blade.cbz") && !name.equals("Handheld Guide.txt")) continue; if (!new File(folder,name).exists()) copy(getAssets().open(name),name); }
                prefs.edit().putBoolean("illustrated",true).apply();
            } catch (IOException e) { toast("示例加载失败"); }
        }
        library();
        if (saved!=null && saved.getString("file")!=null) open(new File(folder,saved.getString("file")));
    }
    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (book!=null) out.putString("file",current.getName());
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive(getWindow());
        else {
            // A dialog may receive the HAT release instead of this window.
            heldHat=0;
            lastTurn=0;
        }
    }
    void library() {
        closeDrawer();
        saveOffset();
        roll=null;
        cancelLayout();
        clearTransition();
        if (book!=null) io.execute(book::close);
        book=null;
        sheet=null;
        setBrightness(-1);
        shelf.show();
        connect();
    }
    void remove(File file) {
        if(detailDialog!=null) detailDialog.dismiss();
        showModal(new AlertDialog.Builder(this).setTitle("从书架移除？").setMessage(file.getName()+"\n将清除本书进度和书签，保留外部原件。")
            .setNegativeButton("取消",null).setPositiveButton("移除",(dialog,i)->{
                if (!file.delete()) { toast("移除失败"); return; }
                String name=file.getName();
                prefs.edit().remove("pos"+name).remove("percent"+name).remove("marks"+name).remove("roll"+name).remove("offset"+name).remove("epubImages"+name).apply();
                library();
            }).create());
    }
    void pick() {
        if (busy) return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try { startActivityForResult(intent,1); }
        catch (ActivityNotFoundException e) { toast("系统未提供文件选择器"); }
    }
    File copy(InputStream stream,String name) throws IOException {
        if (stream==null) throw new IOException("文件不可用");
        try (InputStream in=stream) {
            name=name.replaceAll("[/\\\\\\p{Cntrl}]","_");
            if (!name.matches("(?i).+\\.(txt|epub|mobi|pdf|cbz|zip)")) throw new IOException("不支持的文件格式");
            File dest=new File(folder,name);
            for (int n=2;dest.exists();n++) dest=new File(folder,n+"-"+name);
            File temp=File.createTempFile("import",".part",folder);
            try {
                try (FileOutputStream out=new FileOutputStream(temp)) {
                    byte[] buffer=new byte[65536];
                    int size;
                    while ((size=in.read(buffer))!=-1) out.write(buffer,0,size);
                }
                if (!temp.renameTo(dest)) throw new IOException("保存失败");
                return dest;
            } finally { if (temp.exists()) temp.delete(); }
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code!=1 || result!=RESULT_OK || data==null) return;
        ArrayList<Uri> files=new ArrayList<>();
        ClipData clip=data.getClipData();
        if (clip==null) files.add(data.getData());
        else for (int i=0;i<clip.getItemCount();i++) files.add(clip.getItemAt(i).getUri());
        busy=true;
        toast("正在导入…");
        io.execute(()->{
            int success=0;
            String error="";
            for (Uri uri:files) {
                try {
                    String name=uri.getLastPathSegment();
                    try (Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                        if (c!=null && c.moveToFirst()) name=c.getString(0);
                    }
                    copy(getContentResolver().openInputStream(uri),name);
                    success++;
                } catch (Exception e) { error="  "+e.getMessage(); }
            }
            String message="已导入 "+success+" / "+files.size()+error;
            runOnUiThread(()->{ if (!isDestroyed()) { busy=false; library(); toast(message); } });
        });
    }
    AlertDialog detailDialog;
    void open(File file) {
        if(detailDialog!=null) detailDialog.dismiss();
        if (busy) return;
        busy=true;
        io.execute(()->{
            try {
                Book loaded=Book.open(file);
                runOnUiThread(()->{
                    if (isDestroyed()) { loaded.close(); return; }
                    busy=false;
                    current=file;
                    loaded.migratePositions(prefs,file.getName());
                    file.setLastModified(System.currentTimeMillis());
                    book=loaded;
                    deckTab=0;
                    offset=value("offset"+file.getName());
                    anchor=value("pos"+file.getName());
                    reader();
                });
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(()->{ busy=false; toast("无法打开，请检查格式和文件大小。"+e.getMessage()); });
            }
        });
    }
    void setBrightness(float brightness) {
        WindowManager.LayoutParams lp=getWindow().getAttributes();
        if (lp.screenBrightness==brightness) return;
        lp.screenBrightness=brightness;
        getWindow().setAttributes(lp);
    }
    void enter(View panel,int direction) {
        panel.animate().cancel();
        panel.setAlpha(.55f);
        panel.setTranslationX(direction*dp(22));
        panel.setTranslationY(direction==0?dp(8):0);
        panel.animate().alpha(1).translationX(0).translationY(0).setDuration(165)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    // The old view stays visible, but cannot receive input while the new layout loads.
    private View outgoing;
    private void clearTransition() {
        if (outgoing==null) return;
        outgoing.animate().cancel();
        root.getOverlay().remove(outgoing);
        outgoing=null;
    }
    private void revealReader() {
        if (outgoing==null) return;
        View old=outgoing;
        old.animate().alpha(0).setDuration(180).withEndAction(()->{
            if (outgoing==old) clearTransition();
        }).start();
    }
    private void updateTint() {
        int warm=value("warm");
        root.setForeground(warm==0?null:new ColorDrawable(warm==1?0x18ff9911:0x36ff8811));
    }
    void reader() {
        reader(false);
    }
    void reader(boolean keepControls) {
        anchor=saveOffset();
        roll=null;
        cancelLayout();
        if (outgoing==null && root.getChildCount()>0 && root.getChildAt(0).isLaidOut()) {
            outgoing=root.getChildAt(0);
            outgoing.animate().cancel();
            root.getOverlay().add(outgoing);
        }
        root.removeAllViews();
        LinearLayout column=box(this,true);
        int theme=theme();
        ui=theme==GB?GAME_BOY:CLASSIC;
        root.setBackgroundColor(ui.bg);
        column.setBackgroundColor(PAPER[theme]);
        int brightness=value("brightness");
        setBrightness(brightness==0 ? -1 : brightness/100f);
        sheet=new Sheet(this);
        column.addView(sheet,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        footer=label(this,"正在排版…",12,TEXT[theme]);
        footer.setGravity(Gravity.CENTER);
        footer.setAlpha(ui.gb?1f:.75f);
        footer.setOnClickListener(v->menu());
        column.addView(footer,MATCH_PARENT,value("hide")==1 ? 0 : dp(28));
        if(value("bezel")==1) column.setPadding(dp(12),dp(10),dp(12),dp(10));
        root.addView(column);
        updateTint();
        if (!keepControls || second==null) connect();
    }
    void cancelLayout() {
        layoutId++;
        renderId++;
        if (pending!=null) pending.cancel(true);
        pages=null;
    }
    void paginate(int w,int h) {
        cancelLayout();
        int id=layoutId;
        int margin=dp(book.text==null ? 0 : get("margin",16));
        matched=preview!=null && value("dual")==MATCHED && !scrolling();
        separated=gallery!=null;
        ((View)sheet.getParent()).setBackgroundColor(matched?Color.BLACK:PAPER[theme()]);
        if (preview!=null) lowerScale=PanelScale.ratio(this,preview)*get("lowerScale",100)/100f;
        if (matched) {
            int lowerW=preview.panelWidth(),lowerH=preview.panelHeight();
            float fit=Math.min(1/lowerScale,Math.min(w/(float)lowerW,h/(float)lowerH));
            frameWidth=w=Math.round(lowerW*fit);
            frameHeight=h=Math.round(lowerH*fit);
        }
        float ratio=matched?0:ASPECT[value("ratio")];
        if (ratio>0) {
            if (h>w) ratio=1/ratio;
            w=Math.min(w,Math.round(h*ratio));
            h=Math.min(h,Math.round(w/ratio));
        }
        int width=Math.max(1,Math.min(w-2*margin,book.text==null ? w : dp(800)));
        int height=Math.max(1,h-margin);
        areaW=scrolling() && book.text==null ? width*get("stripWidth",100)/100 : width;
        areaH=height;
        float font=get("size",19)*getResources().getDisplayMetrics().scaledDensity;
        int fontIndex=fontIndex();
        Typeface face=fontIndex==PIXEL?pixel:FONTS[fontIndex];
        int ink=TEXT[theme()];
        float spacing=get("spacing",14)/10f;
        Book source=book;
        boolean picturesBelow=separated;
        pending=layoutWorker.submit(()->{
            try {
                Pages result=new Pages(source,width,height,font,spacing,face,ink,picturesBelow);
                runOnUiThread(()->{
                    if (id!=layoutId) return;
                    pages=result;
                    int initial=result.page(anchor);
                    if(scrolling()) {
                        LinearLayout column=(LinearLayout)sheet.getParent();
                        if(roll!=null) column.removeView(roll);
                        roll=new Roll(this);
                        sheet.setVisibility(View.GONE);
                        column.addView(roll,0,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
                        roll.jump(initial,offset);
                        updatePosition(initial);
                        revealReader();
                    } else {
                        // Keep the exact character across successive font and size changes.
                        offset=0;
                        updatePosition(initial,source.text==null ? initial : anchor);
                        sheet.show(initial);
                    }
                    if(deck!=null && (deck.tab==1 || deck.tab==2)) deck.select(deck.tab);
                    if(drawer!=null && (drawer.tab==1 || drawer.tab==2)) drawer.select(drawer.tab);
                });
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(()->{ if (id==layoutId) { library(); toast("排版失败，文件可能过大"); } });
            }
        });
    }
    void displayPage(int index) {
        if (pages==null || index<0 || index>=pages.size()) return;
        offset=0;
        updatePosition(index);
        if(roll!=null) {
            roll.jump(index,0);
            return;
        }
        sheet.show(index);
    }
    void updatePosition(int index){
        updatePosition(index,pages.start(index));
    }
    private void updatePosition(int index,int position){
        page=index;
        anchor=position;
        int percent=Math.round(100f*(index+1)/pages.size());
        String name=current.getName();
        prefs.edit().putInt("pos"+name,anchor).putInt("percent"+name,percent).apply();
        updateFooter();
        if(deck!=null) deck.update();
        if(drawer!=null) drawer.update();
        renderId++;
        if (preview!=null) preview.show(index+1);
        if (gallery!=null) gallery.show(index);
    }
    private final BroadcastReceiver statusChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            if (active && value("clock")==0) updateFooter();
        }
    };
    private void updateFooter() {
        if (book==null || pages==null || value("hide")==1) return;
        int percent=Math.round(100f*(page+1)/pages.size());
        String status=(isMarked()?"◆   ":"")+(page+1)+" / "+pages.size()+"     ·     "+percent+"%";
        if (value("clock")==0) {
            int battery=getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            CharSequence time=android.text.format.DateFormat.format("HH:mm",System.currentTimeMillis());
            status+="      "+time+(battery>=0?"   "+battery+"%":"");
        }
        footer.setText(status);
    }
    void turn(int delta) {
        if(roll!=null) roll.smoothScrollBy((int)(roll.getHeight()*.85f)*delta,190);
        else displayPage(page+delta);
    }
    void zoom(int delta) {
        if (book.text!=null) {
            setting("size",Math.max(12,Math.min(40,get("size",19)+delta)));
        } else if(roll!=null) setting("stripWidth",Math.max(40,Math.min(100,get("stripWidth",100)+delta*5))); else sheet.scale(delta*.25f);
    }
    class Sheet extends View {
        StaticLayout content;
        Bitmap bitmap;
        float scale=1,dx,dy,startX,startY,lastX,lastY;
        boolean pinched;
        String message="";
        final ScaleGestureDetector detector;
        Sheet(Context c) {
            super(c);
            setBackgroundColor(PAPER[theme()]);
            detector=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                public boolean onScale(ScaleGestureDetector d) {
                    pinched=true;
                    if (bitmap!=null) scale(scale*(d.getScaleFactor()-1));
                    return true;
                }
            });
        }
        void scale(float delta) {
            scale=Math.max(1,Math.min(5,scale+delta));
            pan(0,0);
        }
        void pan(float x,float y) {
            float maxX=(scale-1)*getWidth()/2;
            float maxY=(scale-1)*getHeight()/2;
            dx=Math.max(-maxX,Math.min(maxX,dx+x));
            dy=Math.max(-maxY,Math.min(maxY,dy+y));
            invalidate();
        }
        protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            if (this==sheet && w>0 && h>0) paginate(w,h);
            if (this==preview && w>0 && h>0 && pages!=null) {
                if (matched && (oldW>0 || oldH>0)) refreshPanels();
                else show(page+1);
            }
        }
        int panelWidth() { return getWidth()>0 ? getWidth() : getResources().getDisplayMetrics().widthPixels; }
        int panelHeight() { return getHeight()>0 ? getHeight() : getResources().getDisplayMetrics().heightPixels; }
        float textScale=1;
        int paperWidth,paperHeight;
        private void setFrame() {
            float factor=this==preview?lowerScale:1;
            paperWidth=matched?Math.round(frameWidth*factor):0;
            paperHeight=matched?Math.round(frameHeight*factor):0;
            textScale=matched?factor:1;
            drawnWidth=areaW;
            drawnHeight=areaH;
        }
        void show(int index) {
            setFrame();
            if (index>=pages.size()) { present(index,null,null,"全书完"); return; }
            if (book.text!=null) {
                StaticLayout layout;
                if (this==preview && !matched) {
                    int margin=Math.round(dp(get("margin",16))*lowerScale);
                    drawnWidth=Math.max(1,panelWidth()-2*margin);
                    drawnHeight=Math.max(1,panelHeight()-margin);
                    float font=get("size",19)*MainActivity.this.getResources().getDisplayMetrics().scaledDensity;
                    layout=pages.reflow(index,drawnWidth,drawnHeight,font*lowerScale,this,io);
                } else layout=pages.content(index,this,io);
                present(index,layout,null,"");
                return;
            }
            if (bitmap==null) {
                message="加载中…";
                invalidate();
            }
            int id=renderId;
            Book source=book;
            int width=Math.min(2200,areaW*2),height=Math.min(2800,areaH*2);
            io.execute(()->{
                if (id!=renderId) return;
                Bitmap image=null;
                try { image=source.render(index,width,height); }
                catch (Exception | OutOfMemoryError ignored) {}
                Bitmap result=image;
                runOnUiThread(()->{
                    if (id!=renderId || (this!=sheet && this!=preview)) return;
                    present(index,null,result,result==null ? "页面解码失败" : "");
                });
            });
        }
        int shown=-1,slide;
        int drawnWidth,drawnHeight;
        float fraction=1;
        StaticLayout previousText;
        Bitmap previousImage;
        android.animation.ValueAnimator transition;
        void present(int index,StaticLayout text,Bitmap image,String status) {
            if (transition!=null) transition.cancel();
            int motion=get("animation",1);
            if (motion!=0 && shown!=index && (content!=null || bitmap!=null) && isShown()) {
                previousText=content;
                previousImage=bitmap;
                slide=motion==1 ? Integer.compare(index,shown)*(value("rtl")==1?-1:1) : 0;
                fraction=0;
                transition=android.animation.ValueAnimator.ofFloat(0,1);
                transition.setDuration(195);
                transition.setInterpolator(new android.view.animation.DecelerateInterpolator());
                transition.addUpdateListener(anim->{
                    fraction=(float)anim.getAnimatedValue();
                    invalidate();
                });
                transition.addListener(new android.animation.AnimatorListenerAdapter(){
                    @Override public void onAnimationEnd(android.animation.Animator anim) {
                        previousText=null;
                        previousImage=null;
                        fraction=1;
                        transition=null;
                    }
                });
                transition.start();
            }
            shown=index;
            content=text;
            bitmap=image;
            message=status;
            dx=dy=0;
            scale=1;
            invalidate();
            if (this==sheet) revealReader();
        }
        @Override protected void onDetachedFromWindow() {
            if (transition!=null) transition.cancel();
            super.onDetachedFromWindow();
        }
        protected void onDraw(Canvas canvas) {
            canvas.save();
            if (paperWidth>0) {
                canvas.drawColor(Color.BLACK);
                int left=(getWidth()-paperWidth)/2,top=(getHeight()-paperHeight)/2;
                canvas.clipRect(left,top,left+paperWidth,top+paperHeight);
                getBackground().draw(canvas);
            }
            drawTransition(canvas);
            canvas.restore();
        }
        private void drawTransition(Canvas canvas) {
            if (fraction>=1) {
                drawPage(canvas,content,bitmap);
                return;
            }
            int w=getWidth(),h=getHeight();
            int stride=paperWidth>0?paperWidth:w;
            int left=(w-stride)/2;
            int shift=Math.round(stride*slide*fraction);
            canvas.save();
            canvas.translate(slide*stride-shift,0);
            canvas.clipRect(left,0,left+stride,h);
            drawPage(canvas,content,bitmap);
            canvas.restore();
            if (slide==0) canvas.saveLayerAlpha(0,0,w,h,Math.round(255*(1-fraction)));
            else canvas.save();
            canvas.translate(-shift,0);
            canvas.clipRect(left,0,left+stride,h);
            if (slide==0) getBackground().draw(canvas);
            drawPage(canvas,previousText,previousImage);
            canvas.restore();
        }
        private final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF bounds=new RectF();
        private void drawPage(Canvas canvas,StaticLayout content,Bitmap bitmap) {
            int w=getWidth(),h=getHeight();
            if (content==null && bitmap==null) {
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(TEXT[theme()]);
                if(ui.gb) p.setTypeface(pixel);
                p.setTextSize(dp(16));
                p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(message,w/2f,h/2f,p);
                return;
            }
            float width=bitmap==null ? content.getWidth() : bitmap.getWidth();
            float height=bitmap==null ? drawnHeight : bitmap.getHeight();
            float fit=textScale;
            if (bitmap!=null) {
                fit=getContext()==MainActivity.this || paperWidth>0
                    ? textScale*Math.min(drawnWidth/width,drawnHeight/height) : Math.min(w/width,h/height);
            }
            canvas.save();
            canvas.translate(w/2f+dx,h/2f+dy);
            canvas.scale(fit*scale,fit*scale);
            canvas.translate(-width/2,-height/2);
            bounds.set(0,0,width,height);
            if (bitmap!=null) canvas.drawBitmap(bitmap,null,bounds,filter);
            else content.draw(canvas);
            canvas.restore();
        }
        private boolean openIllustration(float x,float y) {
            if (content==null || pages==null || shown<0 || shown>=pages.size()) return false;
            int id=Pages.illustrationAt(content,(x-getWidth()/2f)/textScale+content.getWidth()/2f,
                    (y-getHeight()/2f)/textScale+drawnHeight/2f);
            if (id<0) return false;
            Gallery.preview(MainActivity.this,shown,id);
            return true;
        }
        public boolean onTouchEvent(MotionEvent event) {
            detector.onTouchEvent(event);
            float x=event.getX(),y=event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pinched=false;
                    startX=lastX=x;
                    startY=lastY=y;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (scale>1 && !pinched) pan(x-lastX,y-lastY);
                    lastX=x;
                    lastY=y;
                    break;
                case MotionEvent.ACTION_UP:
                    if (pinched) break;
                    float distance=Math.max(Math.abs(x-startX),Math.abs(y-startY));
                    int direction=value("rtl")==1?-1:1;
                    if (distance>dp(20)) {
                        if (scale==1) turn(Math.abs(x-startX)>Math.abs(y-startY) ? (x<startX?direction:-direction) : (y<startY?1:-1));
                    } else if (openIllustration(x,y)) return true;
                    else if (x<getWidth()*.3f) turn(-direction);
                    else if (x>getWidth()*.7f) turn(direction);
                    else menu();
                    break;
            }
            return true;
        }
    }
    void dismissSecond() {
        if (second!=null) second.dismiss();
        second=null;
        secondRoot=null;
        shelf.details=null;
        deck=null;
        preview=null;
        gallery=null;
    }
    void connect() {
        if (!active || value("dual")==SINGLE) {
            dismissSecond();
            return;
        }
        // Keep the opaque surface alive across shelf, reader and settings changes.
        if (second!=null && second.isShowing() && second.getDisplay().isValid()
                && second.getDisplay().getState()!=Display.STATE_OFF) {
            updateSecond();
            return;
        }
        dismissSecond();
        int own=getWindowManager().getDefaultDisplay().getDisplayId();
        // Some handheld firmware exposes the internal panel without FLAG_PRESENTATION.
        LinkedHashSet<Display> candidates=new LinkedHashSet<>(Arrays.asList(displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)));
        Collections.addAll(candidates,displays.getDisplays());
        for (Display display:candidates) {
            if ((display.getFlags() & Display.FLAG_PRIVATE)!=0 || display.getDisplayId()==own || !display.isValid() || display.getState()==Display.STATE_OFF) continue;
            try {
                second=new ReaderPresentation(this,display);
                secondRoot=new FrameLayout(second.getContext());
                second.setContentView(secondRoot);
                second.setCancelable(false);
                second.getWindow().setWindowAnimations(0);
                immersive(second.getWindow());
                updateSecond();
                second.show();
                return;
            } catch (WindowManager.InvalidDisplayException | SecurityException | WindowManager.BadTokenException e) { dismissSecond(); }
        }
    }
    void updateSecond() {
        Context c=secondRoot.getContext();
        secondRoot.setBackgroundColor(ui.bg);
        boolean switching=secondRoot.getChildCount()>0;
        secondRoot.removeAllViews();
        shelf.details=null;
        deck=null;
        preview=null;
        gallery=null;
        View panel;
        if (book==null) {
            shelf.details=new FrameLayout(c);
            shelf.choose(shelf.selected);
            panel=shelf.details;
        } else if (value("dual")==NEXT || value("dual")==MATCHED) {
            preview=new Sheet(c);
            panel=preview;
            if (pages!=null) preview.show(page+1);
        } else if (value("dual")==PICTURES && book.hasIllustrations()) {
            gallery=new Gallery(this,c);
            panel=gallery;
            if (pages!=null) gallery.show(page);
        } else {
            deck=new Deck(this,c,false,deckTab);
            panel=deck;
        }
        secondRoot.addView(panel);
        if (switching) enter(panel,0);
    }
    private void refreshPanels() {
        if (!active) return;
        connect();
        if (book!=null && (matched || separated || gallery!=null || preview!=null)) reader(true);
    }
    public void onDisplayAdded(int id) { if (second==null) refreshPanels(); }
    public void onDisplayRemoved(int id) {
        if (second!=null && second.getDisplay().getDisplayId()==id) refreshPanels();
    }
    public void onDisplayChanged(int id) {
        if (value("dual")==SINGLE) return;
        if (second==null || (second.getDisplay().getDisplayId()==id &&
                (!second.isShowing() || second.getDisplay().getState()==Display.STATE_OFF))) refreshPanels();
    }
    protected void onStart() {
        super.onStart();
        active=true;
        displays.registerDisplayListener(this,null);
        IntentFilter status=new IntentFilter(Intent.ACTION_TIME_TICK);
        status.addAction(Intent.ACTION_TIME_CHANGED);
        status.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        status.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(statusChanges,status);
        updateFooter();
        refreshPanels();
    }
    protected void onStop() {
        saveOffset();
        active=false;
        unregisterReceiver(statusChanges);
        displays.unregisterDisplayListener(this);
        dismissSecond();
        super.onStop();
    }
    protected void onDestroy() {
        clearTransition();
        cancelLayout();
        if (book!=null) io.execute(book::close);
        io.shutdown();
        layoutWorker.shutdownNow();
        super.onDestroy();
    }
    Set<String> marks() {
        return prefs.getStringSet("marks"+current.getName(),Collections.emptySet());
    }
    boolean isMarked() {
        for (String position:marks()) if (pages.page(Integer.parseInt(position))==page) return true;
        return false;
    }
    void mark() {
        if (pages==null) return;
        Set<String> updated=new HashSet<>(marks());
        boolean removed=updated.removeIf(n->pages.page(Integer.parseInt(n))==page);
        if (!removed) updated.add(String.valueOf(anchor));
        prefs.edit().putStringSet("marks"+current.getName(),updated).apply();
        toast(removed?"已移除书签":"已添加书签");
        updateFooter();
        if(deck!=null) deck.update();
        if(drawer!=null) drawer.update();
    }
    // A binding capture or choice dialog can sit above both settings and the reader menu.
    private final Deque<Dialog> modals=new ArrayDeque<>();
    <T extends Dialog> T showModal(T dialog) {
        dialog.setOnKeyListener(new MenuKeys());
        dialog.setOnDismissListener(d->modals.remove(dialog));
        dialog.show();
        modals.addLast(dialog);
        return dialog;
    }
    private static final class MenuKeys implements DialogInterface.OnKeyListener {
        private int pressed;

        @Override public boolean onKey(DialogInterface target, int code, KeyEvent event) {
            if (code != KEYCODE_BUTTON_A && code != KEYCODE_BUTTON_B && code != KEYCODE_BACK) return false;
            // A reader binding can open this dialog on key-down. Ignore the trailing key-up.
            if (event.getAction() == ACTION_DOWN && event.getRepeatCount() == 0) pressed = code;
            if (pressed != code) return true;
            if (event.getAction() == ACTION_UP) pressed = 0;
            Dialog dialog = (Dialog) target;
            if (code != KEYCODE_BUTTON_A) {
                if (event.getAction() == ACTION_UP && !event.isCanceled()) dialog.cancel();
                return true;
            }
            if (dialog.getCurrentFocus() == null) dialog.getWindow().getDecorView().requestFocusFromTouch();
            dialog.dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                    KEYCODE_DPAD_CENTER, event.getRepeatCount(), event.getMetaState(), event.getDeviceId(),
                    event.getScanCode(), event.getFlags(), event.getSource()));
            return true;
        }
    }
    Dialog inputDialog() {
        // Dismiss listeners run asynchronously. Skip a closed window even on the next key-up.
        while(!modals.isEmpty() && !modals.peekLast().isShowing()) modals.removeLast();
        if(!modals.isEmpty()) return modals.peekLast();
        return overlay!=null && overlay.isShowing() ? overlay : null;
    }
    void choices(String title,String[] items,java.util.function.IntConsumer select) {
        showModal(new AlertDialog.Builder(this).setTitle(title).setItems(items,(d,i)->select.accept(i)).create());
    }
    void setting(String key,int n) {
        set(key,n);
        switch (key) {
            case "brightness" -> setBrightness(n==0?-1:n/100f);
            case "warm" -> updateTint();
            case "clock" -> updateFooter();
            case "animation" -> { /* Read when the next page arrives. */ }
            case "dual", "lowerScale" -> reader();
            default -> reader(!key.equals("theme"));
        }
        if (deck!=null) deck.select(deck.tab);
        if (drawer==null) return;
        if (key.equals("theme")) {
            drawer=new Deck(this,this,true,drawer.tab);
            overlay.getWindow().setBackgroundDrawable(new ColorDrawable(ui.bg));
            overlay.setContentView(drawer);
            enter(drawer,0);
        } else drawer.select(drawer.tab);
    }
    void menu(){ showDrawer(0); }
    void closeDrawer(){
        if(overlay!=null) overlay.dismiss();
        drawer=null;
        overlay=null;
    }
    void showDrawer(int tab){
        if(book==null) return;
        closeDrawer();
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        overlay=dialog;
        dialog.setOnKeyListener(new MenuKeys());
        drawer=new Deck(this,this,true,tab);
        dialog.setContentView(drawer);
        dialog.setOnDismissListener(d->{
            if(overlay==dialog){ drawer=null; overlay=null; }
        });
        dialog.setCanceledOnTouchOutside(true);
        Window window=dialog.getWindow();
        window.setGravity(Gravity.END);
        window.setWindowAnimations(android.R.style.Animation_Dialog);
        window.setLayout(Math.min(dp(435),root.getWidth()),MATCH_PARENT);
        window.setBackgroundDrawable(new ColorDrawable(ui.bg));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.45f);
        immersive(window);
        dialog.show();
        enter(drawer,1);
    }
    static final int[] DEFAULT_KEYS={KEYCODE_BUTTON_R1,KEYCODE_BUTTON_L1,KEYCODE_BUTTON_A,KEYCODE_BUTTON_B,
        KEYCODE_BUTTON_X,KEYCODE_BUTTON_Y,KEYCODE_BUTTON_START,KEYCODE_BUTTON_SELECT,KEYCODE_BUTTON_R2,KEYCODE_BUTTON_L2};
    int key(int action) { return get("button"+action,DEFAULT_KEYS[action]); }
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        closeDrawer();
        if(book==null) shelf.show();
        else reader();
    }
    void bindings() {
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        LinearLayout panel=box(this,true);
        panel.setPadding(dp(22),dp(12),dp(22),dp(12));
        panel.setBackgroundColor(ui.bg);
        LinearLayout head=box(this,false);
        head.addView(label(this,"手柄设置",21,ui.ink),new LinearLayout.LayoutParams(0,dp(48),1));
        head.addView(shelf.chip(this,"完成",true,dialog::dismiss),dp(82),dp(38));
        panel.addView(head);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=box(this,true);
        scroll.addView(body);
        panel.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        String[] names={"标准","十字键","右手","左手"};
        int[][] presets={DEFAULT_KEYS,
            {KEYCODE_DPAD_RIGHT,KEYCODE_DPAD_LEFT,KEYCODE_BUTTON_Y,KEYCODE_BUTTON_B,KEYCODE_BUTTON_X,KEYCODE_BUTTON_A,KEYCODE_BUTTON_START,KEYCODE_BUTTON_SELECT,KEYCODE_BUTTON_R1,KEYCODE_BUTTON_L1},
            {KEYCODE_BUTTON_R1,KEYCODE_BUTTON_R2,KEYCODE_BUTTON_L1,KEYCODE_BUTTON_B,KEYCODE_BUTTON_A,KEYCODE_BUTTON_Y,KEYCODE_BUTTON_X,KEYCODE_BUTTON_START,KEYCODE_BUTTON_THUMBR,KEYCODE_BUTTON_SELECT},
            {KEYCODE_BUTTON_L1,KEYCODE_BUTTON_R1,KEYCODE_BUTTON_A,KEYCODE_BUTTON_B,KEYCODE_BUTTON_X,KEYCODE_BUTTON_Y,KEYCODE_BUTTON_START,KEYCODE_BUTTON_SELECT,KEYCODE_BUTTON_L2,KEYCODE_BUTTON_R2}};
        LinearLayout profiles=box(this,false);
        body.addView(profiles);
        for(int n=0;n<names.length;n++) {
            int index=n;
            button(profiles,(value("profile")==n?"✓ ":"")+names[n],()->{
                for(int k=0;k<DEFAULT_KEYS.length;k++) set("button"+k,presets[index][k]);
                set("profile",index);
                dialog.dismiss();
                bindings();
            });
        }
        LinearLayout sticks=box(this,false);
        body.addView(sticks);
        button(sticks,"死区 "+get("dead",25)+"%",()->choices("摇杆死区",new String[]{"10%","25%","40%"},n->{set("dead",10+15*n);dialog.dismiss();bindings();}));
        button(sticks,"速度 "+get("speed",14),()->choices("滚动速度",new String[]{"慢","中","快"},n->{set("speed",7*(n+1));dialog.dismiss();bindings();}));
        button(sticks,value("invert")==0?"正向滚动":"反向滚动",()->{set("invert",1-value("invert"));dialog.dismiss();bindings();});
        body.addView(label(this,"  选择动作后按下新按键",13,ui.muted),MATCH_PARENT,dp(32));
        String[] labels={"下一页","上一页","书签","返回书架","切换主题","沉浸模式","菜单","目录","放大","缩小"};
        int columns=getResources().getConfiguration().screenWidthDp<450?1:2;
        LinearLayout row=null;
        for(int i=0;i<labels.length;i++) {
            if(i%columns==0){ row=box(this,false); body.addView(row); }
            int index=i;
            String keyName=KeyEvent.keyCodeToString(key(i)).replace("KEYCODE_","").replace("BUTTON_","");
            button(row,labels[i]+"     "+keyName,()->{
                AlertDialog capture=new AlertDialog.Builder(this).setMessage("请按下新的手柄按键").setNegativeButton("取消",null).create();
                showModal(capture);
                // Capture physical A/B here as well, overriding the normal menu shortcuts.
                capture.setOnKeyListener((window,code,event)->{
                    if(!KeyEvent.isGamepadButton(code) && (code<KEYCODE_DPAD_UP || code>KEYCODE_DPAD_RIGHT)) return false;
                    if(event.getAction()==KeyEvent.ACTION_UP && !event.isCanceled()) {
                        for(int j=0;j<DEFAULT_KEYS.length;j++) if(key(j)==code) set("button"+j,key(index));
                        set("button"+index,code);
                        set("profile",-1);
                        window.dismiss();
                        dialog.dismiss();
                        bindings();
                    }
                    return true;
                });
            });
        }
        dialog.setContentView(panel);
        immersive(dialog.getWindow());
        showModal(dialog);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code=e.getKeyCode();
        if (book==null) {
            if (code==KEYCODE_BUTTON_R1 || code==KEYCODE_BUTTON_L1 || code==KEYCODE_BUTTON_X) {
                if(e.getAction()==KeyEvent.ACTION_DOWN) {
                    if(code==KEYCODE_BUTTON_X) {
                        if(shelf.selected!=null) detailDialog=showModal(new AlertDialog.Builder(this).setView(shelf.detailView(this)).create());
                    } else {
                        shelf.filter=Math.floorMod(shelf.filter+(code==KEYCODE_BUTTON_R1?1:-1),shelf.filters.length);
                        shelf.show();
                    }
                }
                return true;
            }
            if (code==KEYCODE_BUTTON_A) return super.dispatchKeyEvent(new KeyEvent(e.getDownTime(),e.getEventTime(),e.getAction(),KEYCODE_DPAD_CENTER,e.getRepeatCount()));
            return super.dispatchKeyEvent(e);
        }
        if (readingKey(code, e.getAction()==ACTION_DOWN, e.getRepeatCount()>0)) return true;
        // Unassigned controller buttons must not trigger Android's default focus/click fallback.
        return KeyEvent.isGamepadButton(code) || super.dispatchKeyEvent(e);
    }
    private boolean readingKey(int code, boolean down, boolean repeat) {
        int action=-1;
        for (int i=0;i<DEFAULT_KEYS.length;i++) if (code==key(i)) action=i;
        if (action<0) action=switch(code) {
            case KEYCODE_DPAD_RIGHT -> value("rtl");
            case KEYCODE_DPAD_LEFT -> 1-value("rtl");
            case KEYCODE_DPAD_DOWN,KEYCODE_PAGE_DOWN -> 0;
            case KEYCODE_DPAD_UP,KEYCODE_PAGE_UP -> 1;
            case KEYCODE_SPACE -> 5;
            case KEYCODE_ENTER,KEYCODE_MENU,KEYCODE_DPAD_CENTER -> 6;
            default -> -1;
        };
        if (action<0) return false;
        if (!down || (action>1 && repeat)) return true;
        switch(action) {
            case 0 -> turn(1);
            case 1 -> turn(-1);
            case 2 -> mark();
            case 3 -> navigateBack();
            case 4 -> setting("theme",(theme()+1)%THEMES.length);
            case 5 -> setting("hide",1-value("hide"));
            case 6 -> menu();
            case 7 -> showDrawer(1);
            case 8 -> zoom(2);
            case 9 -> zoom(-2);
        }
        return true;
    }
    long lastTurn;
    private int heldHat;
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (book==null || !event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return super.dispatchGenericMotionEvent(event);
        float x=event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float y=event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        // Some firmware sends the D-pad as HAT axes instead of KeyEvents. Use the same
        // bindings, including RTL fallback, and only repeat page turns while held.
        if (x!=0 || y!=0) {
            int code = y!=0 ? (y<0 ? KEYCODE_DPAD_UP : KEYCODE_DPAD_DOWN)
                    : (x<0 ? KEYCODE_DPAD_LEFT : KEYCODE_DPAD_RIGHT);
            boolean repeat = code==heldHat;
            heldHat = code;
            if (!repeat || event.getEventTime()-lastTurn>350) {
                lastTurn = event.getEventTime();
                readingKey(code, true, repeat);
            }
            return true;
        }
        heldHat=0;
        float dead=get("dead",25)/100f;
        x=event.getAxisValue(MotionEvent.AXIS_X);
        y=event.getAxisValue(MotionEvent.AXIS_Y);
        if (Math.abs(x)<=dead) x=0;
        if (Math.abs(y)<=dead) y=event.getAxisValue(MotionEvent.AXIS_RZ);
        if (Math.abs(y)<=dead) y=0;
        if (x==0 && y==0) {
            lastTurn=0;
            return true;
        }
        if(roll!=null && y!=0){
            roll.scrollListBy(Math.round(y*dp(get("speed",14))*(value("invert")==1?-1:1)));
            return true;
        }
        if (sheet.scale>1) { sheet.pan(-x*dp(12),-y*dp(12)); return true; }
        float axis=Math.abs(x)>Math.abs(y)?(value("rtl")==1?-x:x):y;
        if (Math.abs(axis)>.6f && event.getEventTime()-lastTurn>350) {
            lastTurn=event.getEventTime();
            turn(axis>0?1:-1);
        }
        return true;
    }
    // Android 7–12 dispatch system back through Activity.onBackPressed.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() {
        navigateBack();
    }
    private void navigateBack() {
        if (gallery!=null && gallery.closePreview()) return;
        if (book!=null) library();
        else finish();
    }
}
