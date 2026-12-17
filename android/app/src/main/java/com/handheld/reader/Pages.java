package com.handheld.reader;

import android.graphics.*;
import android.text.*;
import android.text.style.ReplacementSpan;
import android.view.View;
import java.util.*;
import java.util.concurrent.Executor;

final class Pages {
    private final ArrayList<Integer> starts = new ArrayList<>();
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final String text;
    private final int width;
    private final float spacing;
    private final int imageCount;
    private final int height;
    private final Book book;
    private final boolean separateImages;

    Pages(Book book, int width, int height, float size, float spacing, Typeface typeface, int color) {
        this(book,width,height,size,spacing,typeface,color,false);
    }

    Pages(Book book,int width,int height,float size,float spacing,Typeface typeface,int color,boolean separateImages) {
        this.book=book;
        this.height=height;
        this.separateImages=separateImages;
        this.width = width;
        this.spacing = spacing;
        text = book.text;
        imageCount = book.images.isEmpty() ? book.anchors.size() : book.images.size();
        if (text == null) return;
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(typeface);
        // Start each bounded layout at a page boundary. Discard its partial final page.
        int offset = 0;
        while (offset < text.length()) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            int end = Math.min(text.length(),offset+12000);
            if (end<text.length() && text.charAt(end-1)=='\n') end--;
            if (Character.isHighSurrogate(text.charAt(end-1)) && end<text.length()) end--;
            StaticLayout block = layout(offset,end,width,height,paint);
            int startLine = 0;
            for (int line=1; line<block.getLineCount(); line++) {
                if (block.getLineStart(line)>=end-offset) break;
                if (block.getLineBottom(line)-block.getLineTop(startLine)>height) {
                    starts.add(offset+block.getLineStart(startLine));
                    startLine=line;
                }
            }
            if (end==text.length() || startLine==0) {
                starts.add(offset+block.getLineStart(startLine));
                offset=end;
            } else offset+=block.getLineStart(startLine);
        }
    }

    private int firstImage(int from) {
        int found=Collections.binarySearch(book.illustrationPositions,from);
        return found<0?-found-1:found;
    }

    private int end(int index) { return index+1<size()?start(index+1):text.length(); }

    List<Integer> illustrations(int index) {
        if (index<0 || index>=size() || !book.hasIllustrations()) return Collections.emptyList();
        int first=firstImage(start(index)),last=firstImage(end(index));
        List<Integer> result=new ArrayList<>(last-first);
        for (int i=first;i<last;i++) result.add(i);
        return result;
    }

    private StaticLayout layout(int from,int to,int width,int height,TextPaint brush) {
        CharSequence part=text.substring(from,to);
        if (book.hasIllustrations()) {
            int first=firstImage(from),last=firstImage(to);
            if (first<last) {
                SpannableString spans=new SpannableString(part);
                int imageHeight=separateImages ? (int)Math.ceil(brush.getFontSpacing())
                        : Math.max(1,Math.round(height*.87f/spacing));
                for (int id=first;id<last;id++) {
                    int pos=book.illustrationPositions.get(id)-from;
                    spans.setSpan(new Illustration(id,width,imageHeight),pos,pos+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                part=spans;
            }
        }
        return StaticLayout.Builder.obtain(part,0,part.length(),brush,width)
            .setIncludePad(false).setLineSpacing(0,spacing)
            .build();
    }

    int size() { return text==null ? imageCount : starts.size(); }
    int start(int index) { return text==null ? index : starts.get(index); }
    int page(int position) {
        if (text==null) return Math.max(0,Math.min(size()-1,position));
        int found=Collections.binarySearch(starts,position);
        return found>=0 ? found : Math.max(0,-found-2);
    }
    StaticLayout content(int index,View target,Executor io) {
        return prepare(layout(start(index),end(index),width,height,paint),target,io);
    }

    // Fit one continuation page to the actual secondary screen at its physical font size.
    StaticLayout reflow(int index,int w,int h,float fontSize,View target,Executor io) {
        TextPaint brush=new TextPaint(paint);
        brush.setTextSize(fontSize);
        int from=start(index),to=Math.min(from+12000,text.length());
        if (to<text.length() && Character.isHighSurrogate(text.charAt(to-1))) to--;
        StaticLayout block=layout(from,to,w,h,brush);
        for (int line=1;line<block.getLineCount();line++) {
            if (block.getLineBottom(line)>h) {
                to=from+block.getLineStart(line);
                block=layout(from,to,w,h,brush);
                break;
            }
        }
        return prepare(block,target,io);
    }

    private StaticLayout prepare(StaticLayout layout,View target,Executor io) {
        if (!separateImages && layout.getText() instanceof Spanned part) {
            for (Illustration image:part.getSpans(0,part.length(),Illustration.class)) {
                io.execute(()->{
                    Bitmap loaded=null;
                    try { loaded=book.illustration(image.id,image.width,image.height); }
                    catch (Exception | OutOfMemoryError ignored) {}
                    image.bitmap=loaded;
                    image.ready=true;
                    target.postInvalidate();
                });
            }
        }
        return layout;
    }

    static int illustrationAt(StaticLayout layout,float x,float y) {
        if (layout==null || x<0 || y<0 || x>=layout.getWidth() || y>=layout.getHeight()
                || !(layout.getText() instanceof Spanned part)) return -1;
        int line=layout.getLineForVertical((int)y);
        int start=layout.getLineStart(line);
        if (start>=part.length()) return -1;
        Illustration[] hits=part.getSpans(start,start+1,Illustration.class);
        if (hits.length==0) return -1;
        Illustration image=hits[0];
        return y>=layout.getLineBaseline(line)-image.height && y<layout.getLineBaseline(line)?image.id:-1;
    }

    // A fixed line box prevents re-pagination when a bitmap finishes decoding.
    private final class Illustration extends ReplacementSpan {
        final int id,width,height;
        volatile Bitmap bitmap;
        volatile boolean ready;
        final RectF bounds=new RectF();
        final Paint filter=new Paint(Paint.FILTER_BITMAP_FLAG);

        Illustration(int id,int width,int height) {
            this.id=id;
            this.width=width;
            this.height=height;
        }

        @Override public int getSize(Paint p,CharSequence s,int start,int end,Paint.FontMetricsInt metrics) {
            if (metrics!=null) {
                metrics.top=metrics.ascent=-height;
                metrics.bottom=metrics.descent=0;
            }
            return width;
        }

        @Override public void draw(Canvas canvas,CharSequence s,int start,int end,float x,
                                   int top,int baseline,int bottom,Paint p) {
            Bitmap bmp=bitmap;
            if (bmp==null) {
                String label=separateImages?"〔 插图 "+(id+1)+" 〕":ready?"图片解码失败":"正在加载插图…";
                float center=baseline-height/2f;
                canvas.drawText(label,x+(width-p.measureText(label))/2,center-(p.ascent()+p.descent())/2,p);
                return;
            }
            float ratio=Math.min(width/(float)bmp.getWidth(),height/(float)bmp.getHeight());
            float w=ratio*bmp.getWidth(),h=ratio*bmp.getHeight();
            float left=x+(width-w)/2,y=baseline-(height+h)/2;
            bounds.set(left,y,left+w,y+h);
            canvas.drawBitmap(bmp,null,bounds,filter);
        }
    }
}
