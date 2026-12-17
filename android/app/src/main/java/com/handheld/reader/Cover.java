package com.handheld.reader;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.util.LruCache;
import java.util.*;
import java.io.*;
import java.util.zip.*;

/** Art is rendered once per title in a fixed 2:3 design space. */
final class Cover extends View {
    static final String[] SAMPLES={"The Time Machine.txt","The Art of War.txt","Journey to the Center of the Earth.txt","Cyber Blade.cbz","Handheld Guide.txt"};
    static final String[] TITLES={"时间机器","孙子兵法","地心游记","赛博之刃","掌机指南"};
    static final String[] AUTHORS={"H. G. Wells","孙武","Jules Verne","Studio Handheld","Handheld Reader"};
    static final String[] NOTES={"维多利亚时代的一位发明家穿越到公元八十万年，揭开人类未来的秘密。","从始计到兵势，探索古代兵法中关于时机、地形与谋略的智慧。","一张古老的羊皮纸，引领一行探险者沿冰岛火山口深入地底世界。","在霓虹照亮的未来涩谷，一道神秘信号唤醒了沉睡的城市。","了解屏幕比例、手柄映射、OLED 续航和电子书格式。"};
    static final int[] COLORS={0xff52daca,0xffff855c,0xffffc452,0xffff629b,0xff93afff};
    static int sample(File file) { return Arrays.asList(SAMPLES).indexOf(file.getName()); }
    static String title(File file) {
        int n=sample(file);
        String name=file.getName();
        return n<0 ? name.substring(0,name.lastIndexOf('.')) : TITLES[n];
    }
    static String format(File file) {
        String name=file.getName();
        return name.substring(name.lastIndexOf('.')+1).toUpperCase(Locale.ROOT);
    }
    static int style(File file) {
        int n=sample(file);
        return n<0 ? Math.floorMod(file.getName().hashCode(),5) : n;
    }
    static final LruCache<String,Bitmap> cache=new LruCache<>(20);
    final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    final RectF bounds=new RectF();
    final Path clip=new Path();
    Bitmap art;
    Cover(MainActivity owner,Context context,File file) {
        super(context);
        String key=file.getAbsolutePath()+file.length();
        art=cache.get(key);
        if(art!=null) return;
        art=illustrate(file);
        cache.put(key,art);
        if(sample(file)<0 && !format(file).equals("TXT") && !format(file).equals("MOBI")) {
            owner.io.execute(()->{
                try {
                    Bitmap image=thumbnail(file);
                    if(image!=null) {
                        Bitmap scaled=Bitmap.createScaledBitmap(image,360,540,true);
                        cache.put(key,scaled);
                        post(()->{ art=scaled; invalidate(); });
                    }
                } catch(Exception | OutOfMemoryError ignored) { /* Keep the illustrated fallback. */ }
            });
        }
    }
    private static Bitmap thumbnail(File file) throws Exception {
        if(!format(file).equals("EPUB")) {
            try(Book source=Book.open(file)) { return source.render(0,360,540); }
        }
        try(ZipFile zip=new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries=zip.entries();
            ZipEntry first=null;
            while(entries.hasMoreElements()) {
                ZipEntry entry=entries.nextElement();
                String path=entry.getName().toLowerCase(Locale.ROOT);
                if(!path.matches(".*\\.(png|jpe?g|webp)")) continue;
                if(first==null) first=entry;
                if(path.contains("cover")) { first=entry; break; }
            }
            if(first==null) return null;
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inJustDecodeBounds=true;
            try(InputStream input=zip.getInputStream(first)) { BitmapFactory.decodeStream(input,null,options); }
            options.inJustDecodeBounds=false;
            options.inSampleSize=1;
            while(Math.max(options.outHeight,options.outWidth)/options.inSampleSize>1200) options.inSampleSize*=2;
            try(InputStream input=zip.getInputStream(first)) { return BitmapFactory.decodeStream(input,null,options); }
        }
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        bounds.set(0,0,w,h);
        clip.reset();
        clip.addRoundRect(bounds,w*.045f,w*.045f,Path.Direction.CW);
    }
    @Override protected void onDraw(Canvas canvas) {
        canvas.clipPath(clip);
        canvas.drawBitmap(art,null,bounds,ink);
    }
    private Bitmap illustrate(File file) {
        int style=style(file);
        int night=new int[]{0xff072634,0xff2d1a23,0xff132832,0xff190d35,0xff0d1c45}[style];
        int sky=new int[]{0xff106880,0xffe6391d,0xffeb8d2f,0xff812786,0xff274bcb}[style];
        int light=new int[]{0xffb8fbe3,0xffffe9b9,0xffffe197,0xffff6ba9,0xffc2eafa}[style];
        Bitmap image=Bitmap.createBitmap(400,600,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Random r=new Random(file.getName().hashCode());
        p.setShader(new LinearGradient(0,0,0,470,new int[]{night,sky,light},null,Shader.TileMode.CLAMP));
        c.drawPaint(p);
        p.setShader(null);
        for(int i=0;i<160;i++) {
            p.setColor(light);
            p.setAlpha(50+r.nextInt(170));
            c.drawCircle(r.nextInt(400),r.nextInt(400),r.nextFloat()*2,p);
        }
        p.setColor(light);
        if(style==0) {
            c.save();
            c.translate(200,238);
            for(int i=0;i<10;i++) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(i%3==0?5:1);
                c.drawCircle(0,0,46+i*14,p);
            }
            for(int i=0;i<60;i++) {
                p.setStrokeWidth(i%5==0?6:2);
                c.drawLine(0,-165,0,i%5==0?-135:-155,p);
                c.rotate(6);
            }
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(7);
            c.drawLine(0,0,72,-96,p);
            c.drawLine(0,0,-62,-48,p);
            c.drawCircle(0,0,12,p);
            c.restore();
        } else if(style==3) {
            for(int i=0;i<15;i++) {
                int y=96+i*17;
                float width=(float)Math.sqrt(125*125-(y-215)*(y-215));
                c.drawRect(200-width,y,200+width,y+16-i*.7f,p);
            }
        } else c.drawCircle(style==1?246:180,216,style==2?65:109,p);
        for(int layer=0;layer<5;layer++) {
            p.setColor(night);
            p.setAlpha(75+45*layer);
            Path ridge=new Path();
            ridge.moveTo(0,600);
            for(int x=0;x<=420;x+=10) {
                int y=310+layer*37-(int)(Math.abs(x-200)*.55)-r.nextInt(13);
                y+=32*Math.sin(x*.021+layer*2);
                if(style==3) {
                    y-=r.nextInt(88);
                    ridge.lineTo(x,y);
                    ridge.lineTo(x+10,y);
                } else ridge.lineTo(x,y);
            }
            ridge.lineTo(420,600);
            ridge.close();
            c.drawPath(ridge,p);
        }
        p.setColor(night);
        if(style==1) {
            for(int i=0;i<4;i++) {
                int y=230+i*30;
                int radius=36+i*10;
                Path roof=new Path();
                roof.moveTo(130,y-32);
                roof.quadTo(130+radius/2,y,130+radius,y-10);
                roof.quadTo(130,y+18,130-radius,y-10);
                roof.quadTo(130-radius/2,y,130,y-32);
                c.drawPath(roof,p);
                c.drawRect(130-radius/2,y,130+radius/2,y+36,p);
            }
            c.drawRect(128,174,132,233,p);
            for(int i=0;i<9;i++) {
                int x=200+r.nextInt(172),y=125+r.nextInt(95);
                p.setStrokeWidth(3);
                c.drawLine(x-11,y-4,x,y+3,p);
                c.drawLine(x,y+3,x+8,y-6,p);
            }
        } else if(style==2) {
            for(int x=0;x<400;x+=10) c.drawRect(x,0,x+11,30+r.nextInt(75)+Math.abs(x-200)*.6f,p);
            for(int i=0;i<6;i++) {
                int x=i<3?24+i*42:280+(i-3)*48;
                int y=175+r.nextInt(130);
                c.drawRect(x-6,y,x+6,450,p);
                c.drawArc(x-50,y-35,x+50,y+36,180,180,true,p);
                p.setColor(light);
                c.drawOval(x-49,y-4,x+49,y+5,p);
                p.setColor(night);
            }
        } else if(style==4) {
            c.save();
            c.rotate(-18,200,240);
            p.setColor(0xff53609f);
            c.drawRoundRect(125,117,283,379,24,24,p);
            p.setColor(0xfff7ecd3);
            c.drawRoundRect(116,104,274,366,22,22,p);
            p.setColor(night);
            c.drawRoundRect(128,121,262,230,12,12,p);
            p.setColor(0xff9abb7c);
            c.drawRect(146,134,244,211,p);
            p.setColor(night);
            c.drawRect(131,277,183,293,p);
            c.drawRect(149,259,165,311,p);
            p.setColor(0xffb43855);
            c.drawCircle(216,291,13,p);
            c.drawCircle(248,275,13,p);
            c.restore();
        } else {
            int y=style==3?205:325;
            c.drawCircle(196,y,14,p);
            Path coat=new Path();
            coat.moveTo(173,y+17);
            coat.lineTo(216,y+9);
            coat.lineTo(240,440);
            coat.lineTo(116,440);
            coat.close();
            c.drawPath(coat,p);
            if(style==3) {
                p.setColor(0xffff3680);
                p.setStrokeWidth(10);
                c.drawLine(210,355,365,130,p);
                p.setColor(Color.WHITE);
                p.setStrokeWidth(3);
                c.drawLine(210,355,365,130,p);
            }
        }
        p.setShader(new LinearGradient(0,350,0,490,0,night,Shader.TileMode.CLAMP));
        c.drawRect(0,350,400,600,p);
        p.setShader(null);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xfffff4db);
        p.setTypeface(Typeface.create(style==3?"sans-serif-black":"serif",Typeface.BOLD));
        String title=sample(file)<0?title(file):new String[]{"TIME MACHINE","THE ART OF WAR","JOURNEY","CYBER BLADE","HANDHELD"}[style];
        if(title.length()>16) title=title.substring(0,15)+"…";
        p.setTextSize(54);
        if(p.measureText(title)>344) p.setTextSize(54*344/p.measureText(title));
        c.drawText(title,200,493,p);
        p.setTextSize(17);
        p.setLetterSpacing(.16f);
        p.setColor(light);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        String sub=sample(file)<0?format(file):new String[]{"H. G. WELLS","SUN TZU","TO THE CENTER OF THE EARTH","NEO SHIBUYA 2099","HARDWARE GUIDE"}[style];
        if(p.measureText(sub)>350) p.setTextSize(15);
        c.drawText(sub,200,540,p);
        p.setShader(new LinearGradient(0,0,36,0,new int[]{0x60000000,0x20ffffff,0x45000000,0},null,Shader.TileMode.CLAMP));
        c.drawRect(0,0,36,600,p);
        return image;
    }
}