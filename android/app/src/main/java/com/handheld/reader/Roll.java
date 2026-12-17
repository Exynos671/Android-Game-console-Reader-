package com.handheld.reader;

import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.text.StaticLayout;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Virtualized vertical reader. Rows use the same anchors as the paged reader. */
final class Roll extends ListView {
    final MainActivity a;
    final Book source;
    final Pages pages;
    final int width;
    final Map<Integer,Integer> heights=new HashMap<>();
    int restorePage,restoreOffset;
    boolean restoring;
    private float touchX,touchY;
    Roll(MainActivity owner) {
        super(owner);
        a=owner;
        source=a.book;
        pages=a.pages;
        width=a.areaW;
        setDivider(null);
        setSelector(new ColorDrawable(0));
        setVerticalScrollBarEnabled(false);
        setAdapter(new BaseAdapter() {
            public int getCount(){ return pages.size(); }
            public Object getItem(int i){ return i; }
            public long getItemId(int i){ return i; }
            public View getView(int index,View recycled,ViewGroup parent){
                Row row=recycled==null?new Row():(Row)recycled;
                row.bind(index);
                return row;
            }
        });
        setOnItemClickListener((p,v,i,id)->{
            Row row=(Row)v;
            int image=Pages.illustrationAt(row.layout,touchX-(getWidth()-width)/2f,touchY-v.getTop());
            if (image>=0) Gallery.preview(a,i,image);
            else a.menu();
        });
        setOnScrollListener(new OnScrollListener(){
            public void onScrollStateChanged(AbsListView list,int state){
                if(state==SCROLL_STATE_TOUCH_SCROLL) restoring=false;
                save();
            }
            public void onScroll(AbsListView list,int first,int count,int total){ save(); }
        });
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_UP){
            touchX=event.getX();
            touchY=event.getY();
        }
        return super.onTouchEvent(event);
    }
    int topAnchor(){
        return pages.start(restoring ? restorePage : getFirstVisiblePosition());
    }
    void save(){
        if(a.roll!=this || getChildCount()==0 || restoring) return;
        int pos=getFirstVisiblePosition();
        int middle=pointToPosition(getWidth()/2,getHeight()/2);
        if(middle!=INVALID_POSITION) pos=middle;
        if(a.page!=pos) a.updatePosition(pos);
        a.offset=Math.max(0,-getChildAt(0).getTop());
    }
    void jump(int index,int offset){
        restorePage=index;
        restoreOffset=offset;
        restoring=true;
        setSelectionFromTop(index,-offset);
        postOnAnimation(()->{
            if(a.roll!=this) return;
            if(source.text!=null || heights.containsKey(index) || offset==0) restoring=false;
            save();
        });
    }
    final class Row extends View {
        volatile int bound=-1;
        StaticLayout layout;
        Bitmap image;
        boolean failed;
        final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
        final Rect target=new Rect();
        Row(){
            super(a);
            paint.setTextSize(a.dp(16));
            paint.setColor(MainActivity.TEXT[a.theme()]);
            if(a.ui.gb) paint.setTypeface(a.pixel);
        }
        void bind(int index){
            if(bound==index) return;
            bound=index;
            image=null;
            failed=false;
            if(source.text!=null) layout=pages.content(index,this,a.io);
            else a.io.execute(()->{
                if(bound!=index || a.roll!=Roll.this) return;
                Bitmap result=null;
                try { result=source.render(index,Math.min(2048,width),2800); }
                catch(Exception | OutOfMemoryError ignored) {}
                Bitmap loaded=result;
                post(()->{
                    if(bound!=index || a.roll!=Roll.this) return;
                    image=loaded;
                    failed=image==null;
                    int h=failed?a.dp(100):Math.max(1,Math.round(width*(float)image.getHeight()/image.getWidth()));
                    heights.put(index,h);
                    requestLayout();
                    invalidate();
                    if(restoring && index==restorePage) jump(index,restoreOffset);
                });
            });
            requestLayout();
            invalidate();
        }
        protected void onMeasure(int w,int h){
            int height=heights.getOrDefault(bound,Math.max(a.areaH,width));
            if(layout!=null) {
                height=layout.getHeight();
                int last=layout.getLineCount()-1;
                if(last>0 && layout.getLineStart(last)==layout.getText().length()) height=layout.getLineTop(last);
            }
            setMeasuredDimension(MeasureSpec.getSize(w),Math.max(1,height));
        }
        protected void onDraw(Canvas canvas){
            canvas.translate((getWidth()-width)/2f,0);
            if(layout!=null) layout.draw(canvas);
            else if(image!=null) {
                target.set(0,0,width,getHeight());
                canvas.drawBitmap(image,null,target,paint);
            } else canvas.drawText(failed?"页面解码失败":"正在加载…",24,65,paint);
        }
    }
}
