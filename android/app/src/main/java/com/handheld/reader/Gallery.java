package com.handheld.reader;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.util.Collections;
import java.util.List;
import static android.view.ViewGroup.LayoutParams.*;

/** The lower panel and the single-screen image dialog share the same viewer. */
final class Gallery extends LinearLayout {
    private final MainActivity owner;
    private final TextView title, previous, next, action, status, fit;
    private final LinearLayout tools;
    private final Picture picture;
    private Dialog dialog;
    private Pages layout;
    private List<Integer> images=Collections.emptyList();
    private int page=-1, index;
    private boolean expanded;
    private volatile int request;

    Gallery(MainActivity owner,Context c) {
        super(c);
        this.owner=owner;
        setOrientation(VERTICAL);
        setBackgroundColor(owner.ui.bg);
        LinearLayout head=owner.box(c,false);
        head.setPadding(dp(10),0,dp(4),0);
        title=owner.label(c,"本页插图",14,owner.ui.ink);
        head.addView(title,new LayoutParams(0,MATCH_PARENT,1));
        previous=button(head,"‹",()->step(-1),42);
        previous.setContentDescription("上一张插图");
        next=button(head,"›",()->step(1),42);
        next.setContentDescription("下一张插图");
        action=button(head,"设置",()->{
            if (!closePreview() && owner.inputDialog()==null) owner.showDrawer(4);
        },58);
        addView(head,MATCH_PARENT,dp(48));

        FrameLayout stage=new FrameLayout(c);
        picture=new Picture(c);
        stage.addView(picture,MATCH_PARENT,MATCH_PARENT);
        status=owner.label(c,"正在排版…",15,owner.ui.muted);
        status.setGravity(Gravity.CENTER);
        stage.addView(status,MATCH_PARENT,MATCH_PARENT);
        addView(stage,new LayoutParams(MATCH_PARENT,0,1));

        tools=owner.box(c,false);
        tools.setGravity(Gravity.CENTER);
        button(tools,"−",()->picture.zoomBy(1/1.5f),52).setContentDescription("缩小");
        fit=button(tools,"100%",picture::reset,86);
        fit.setContentDescription("还原大小");
        button(tools,"＋",()->picture.zoomBy(1.5f),52).setContentDescription("放大");
        addView(tools,MATCH_PARENT,dp(48));
        updateControls();
    }

    private int dp(int value) {
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    private TextView button(LinearLayout row,String label,Runnable click,int width) {
        TextView button=owner.shelf.chip(getContext(),label,false,click);
        LayoutParams params=new LayoutParams(dp(width),dp(40));
        params.setMargins(dp(2),0,dp(2),0);
        row.addView(button,params);
        return button;
    }

    static void preview(MainActivity owner,int page,int imageId) {
        if (owner.inputDialog()!=null || owner.pages==null || owner.isFinishing()) return;
        Gallery viewer=new Gallery(owner,owner);
        viewer.show(page);
        int selected=viewer.images.indexOf(imageId);
        if (selected<0) return;
        viewer.index=selected;
        viewer.expanded=true;
        viewer.dialog=new Dialog(owner,android.R.style.Theme_Material_NoActionBar);
        viewer.dialog.setContentView(viewer);
        owner.immersive(viewer.dialog.getWindow());
        owner.showModal(viewer.dialog);
    }

    void show(int page) {
        Pages pages=owner.pages;
        if (pages==null || page<0 || page>=pages.size()) return;
        if (pages==layout && this.page==page) return;
        layout=pages;
        this.page=page;
        images=layout.illustrations(page);
        index=0;
        expanded=false;
        if (isAttachedToWindow()) load();
    }

    boolean closePreview() {
        if (!expanded) return false;
        if (dialog!=null) dialog.dismiss();
        else {
            expanded=false;
            picture.reset();
            updateControls();
        }
        return true;
    }

    private void updateControls() {
        boolean multiple=images.size()>1;
        String name=page<0 ? "本页插图" : "第 "+(page+1)+" 页";
        if (multiple) name+="    "+(index+1)+" / "+images.size();
        else if (!images.isEmpty() && !expanded) name+="    点按预览";
        title.setText(name);
        previous.setVisibility(multiple?VISIBLE:GONE);
        next.setVisibility(multiple?VISIBLE:GONE);
        action.setText(expanded ? "关闭" : "设置");
        tools.setVisibility(expanded?VISIBLE:GONE);
        picture.invalidate();
    }

    private void step(int delta) {
        if (images.size()<2) return;
        index=Math.floorMod(index+delta,images.size());
        load();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (layout!=null) load();
    }

    @Override protected void onDetachedFromWindow() {
        request++;
        picture.image=null;
        super.onDetachedFromWindow();
    }

    private void load() {
        int ticket=++request;
        updateControls();
        picture.image=null;
        picture.reset();
        status.setVisibility(VISIBLE);
        if (images.isEmpty()) {
            status.setText("本页没有插图");
            return;
        }
        status.setText("正在加载插图…");
        int imageId=images.get(index);
        Book source=owner.book;
        DisplayMetrics metrics=getResources().getDisplayMetrics();
        int edge=Math.min(2560,Math.max(metrics.widthPixels,metrics.heightPixels)*2);
        owner.io.execute(()->{
            if (request!=ticket) return;
            Bitmap decoded;
            try { decoded=source.illustration(imageId,edge,edge); }
            catch (Exception | OutOfMemoryError error) { decoded=null; }
            Bitmap image=decoded;
            owner.runOnUiThread(()->{
                if (request!=ticket || source!=owner.book || layout!=owner.pages) return;
                if (image==null) {
                    status.setText("无法读取这张插图");
                    return;
                }
                status.setVisibility(GONE);
                picture.image=image;
                owner.enter(picture,0);
                picture.invalidate();
            });
        });
    }

    private final class Picture extends View {
        private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF frame=new RectF();
        private final ScaleGestureDetector pinch;
        private final GestureDetector gestures;
        private Bitmap image;
        private float scale=1, x, y;

        Picture(Context context) {
            super(context);
            setContentDescription("预览插图");
            setOnClickListener(v->{
                if (image==null || expanded) return;
                expand();
            });
            pinch=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector d) {
                    zoom(d.getScaleFactor(),d.getFocusX(),d.getFocusY());
                    return true;
                }
            });
            gestures=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapUp(MotionEvent e) { return performClick(); }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (scale>1) reset();
                    else zoom(2,e.getX(),e.getY());
                    return true;
                }
                @Override public boolean onScroll(MotionEvent first,MotionEvent last,float dx,float dy) {
                    if (scale>1 && !pinch.isInProgress()) {
                        x-=dx;
                        y-=dy;
                        invalidate();
                    }
                    return true;
                }
            });
        }

        private void expand() {
            if (expanded) return;
            expanded=true;
            updateControls();
            owner.enter(tools,0);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (image==null) return false;
            pinch.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }

        void reset() {
            x=y=0;
            scale=1;
            fit.setText("100%");
            invalidate();
        }

        void zoomBy(float factor) { zoom(factor,getWidth()/2f,getHeight()/2f); }

        private void zoom(float factor,float fx,float fy) {
            if (image==null) return;
            expand();
            float target=Math.max(1,Math.min(6,scale*factor));
            if (target==1) { reset(); return; }
            // Anchor the same image pixel under the user's pinch or double tap.
            x+=(fx-getWidth()/2f-x)*(1-target/scale);
            y+=(fy-getHeight()/2f-y)*(1-target/scale);
            scale=target;
            fit.setText(Math.round(scale*100)+"%");
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (image==null) return;
            float w=getWidth(), h=getHeight();
            float ratio=Math.min(w/image.getWidth(),h/image.getHeight())*scale;
            if (!expanded) ratio*=.8f;
            float iw=image.getWidth()*ratio, ih=image.getHeight()*ratio;
            float limitX=Math.max(0,(iw-w)/2), limitY=Math.max(0,(ih-h)/2);
            x=Math.max(-limitX,Math.min(limitX,x));
            y=Math.max(-limitY,Math.min(limitY,y));
            frame.set((w-iw)/2+x,(h-ih)/2+y,(w+iw)/2+x,(h+ih)/2+y);
            canvas.drawBitmap(image,null,frame,paint);
        }
    }
}
