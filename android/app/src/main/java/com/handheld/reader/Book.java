package com.handheld.reader;

import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.Html;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

final class Book implements Closeable {
    final List<String> titles = new ArrayList<>();
    final List<Integer> anchors = new ArrayList<>();
    final List<ZipEntry> images = new ArrayList<>();
    final List<Integer> illustrationPositions = new ArrayList<>();
    private final List<ZipEntry> illustrations = new ArrayList<>();
    private final TreeMap<Integer,Integer> legacyShifts = new TreeMap<>();
    private PdfRenderer pdf;
    private ZipFile zip;
    String text;
    private static final int LIMIT = 16 << 20;

    static Book open(File file) throws Exception {
        Book book = new Book();
        String name = file.getName().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".pdf")) {
                ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                try { book.pdf = new PdfRenderer(fd); }
                catch (Exception e) { fd.close(); throw e; }
            } else if (name.endsWith(".txt") || name.endsWith(".mobi")) {
                byte[] raw = read(new FileInputStream(file));
                book.text = (name.endsWith(".txt") ? decode(raw) : mobi(raw)).replace("\r", "").trim();
                Matcher headings = Pattern.compile("(?im)^[ \\t]*(?:第.{1,12}[章回节卷篇部]|chapter\\s+|section\\s+|序章|尾声).{0,80}$").matcher(book.text);
                while (headings.find()) book.chapter(headings.group().trim(), headings.start());
            } else {
                book.zip = new ZipFile(file);
                if (name.endsWith(".epub")) book.epub();
                else {
                    Enumeration<? extends ZipEntry> entries = book.zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (entry.getName().matches("(?i)^(?!__MACOSX/).+\\.(png|jpe?g|webp|gif|bmp)$")) book.images.add(entry);
                    }
                    android.icu.text.RuleBasedCollator order = (android.icu.text.RuleBasedCollator)android.icu.text.Collator.getInstance(Locale.ROOT);
                    order.setNumericCollation(true);
                    book.images.sort((a,b) -> order.compare(a.getName(), b.getName()));
                }
            }
            if (book.text == null) {
                int count = book.pdf == null ? book.images.size() : book.pdf.getPageCount();
                if (count == 0) throw new IOException("找不到可读页面");
                for (int i=0; i<count; i++) book.chapter("第 " + (i+1) + " 页", i);
            } else {
                if (book.text.trim().isEmpty()) throw new IOException("没有可读文字");
                if (book.anchors.isEmpty() || book.anchors.get(0) != 0) {
                    book.anchors.add(0, 0);
                    book.titles.add(0, "开篇");
                }
            }
            return book;
        } catch (Exception | OutOfMemoryError error) {
            book.close();
            throw error;
        }
    }

    private void chapter(String title, int offset) {
        titles.add(title);
        anchors.add(offset);
    }

    private static byte[] read(InputStream stream) throws IOException {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int size;
            while ((size = in.read(buf)) != -1) {
                if (out.size()+size > LIMIT) throw new IOException("文字或章节超过 16 MiB");
                out.write(buf,0,size);
            }
            return out.toByteArray();
        }
    }

    private static String decode(byte[] raw) {
        if (raw.length >= 2 && ((raw[0]==-1 && raw[1]==-2) || (raw[0]==-2 && raw[1]==-1))) return new String(raw, StandardCharsets.UTF_16);
        try { return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString().replace("\uFEFF", ""); }
        catch (CharacterCodingException e) { return new String(raw, Charset.forName("GB18030")); }
    }

    private static String plain(String html) {
        String body = html.replaceAll("(?is)<(head|style|script)\\b[^>]*>.*?</\\1>", "");
        return Html.fromHtml(body, Html.FROM_HTML_MODE_COMPACT).toString().replace("\uFFFC", "").trim();
    }

    private byte[] entry(String path) throws IOException {
        ZipEntry item = zip.getEntry(path);
        if (item == null) throw new IOException("EPUB 缺少 " + path);
        return read(zip.getInputStream(item));
    }

    private XmlPullParser xml(String path) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new ByteArrayInputStream(entry(path)), null);
        return parser;
    }

    // Decode after splitting query and fragment, preserving %23 in file names.
    private ZipEntry resolve(String base,String href) {
        if (href==null) return null;
        String relative=href.trim().replace('\\','/').split("[?#]",2)[0];
        if (relative.isEmpty() || relative.startsWith("//") || relative.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) return null;
        String parent=relative.startsWith("/")?"":base.substring(0,base.lastIndexOf('/')+1);
        ArrayDeque<String> parts=new ArrayDeque<>();
        for (String part:(parent+Uri.decode(relative)).split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (parts.isEmpty()) return null;
                parts.removeLast();
            } else parts.addLast(part);
        }
        String path=android.text.TextUtils.join("/",parts);
        ZipEntry item=zip.getEntry(path);
        return item==null?zip.getEntry(path.replace('/','\\')):item;
    }

    private static final Pattern SVG_IMAGE=Pattern.compile(
        "(?is)<(?:[\\w.-]+:)?image\\b[^>]*?\\s(?:xlink:)?href\\s*=\\s*(\"[^\"]*\"|'[^']*')[^>]*>");

    private Spanned parseChapter(String name) throws IOException {
        String html=decode(entry(name)).replaceAll("(?is)<(head|style|script)\\b[^>]*>.*?</\\1>", "");
        String source=SVG_IMAGE.matcher(html).replaceAll("<img src=$1 />")
                .replaceAll("(?i)<[\\w.-]+:img\\b", "<img");
        return Html.fromHtml(source,Html.FROM_HTML_MODE_COMPACT);
    }

    private ZipEntry picture(String base,String href) {
        ZipEntry item=resolve(base,href);
        if (item==null || !item.getName().toLowerCase(Locale.ROOT).endsWith(".svg")) return item;
        try {
            Spanned svg=parseChapter(item.getName());
            ImageSpan[] nested=svg.getSpans(0,svg.length(),ImageSpan.class);
            if (nested.length>0) return resolve(item.getName(),nested[0].getSource());
        } catch (IOException ignored) { /* Keep the rest of the chapter readable. */ }
        return item;
    }

    private void addPicture(StringBuilder result,ZipEntry item,int oldPosition) {
        if (result.length()>0 && result.charAt(result.length()-1)!='\n') result.append('\n');
        illustrationPositions.add(result.length());
        illustrations.add(item);
        result.append('\uFFFC');
        legacyShifts.put(oldPosition,result.length()-oldPosition);
    }

    // Build the text exactly as in the text-only reader, inserting isolated image
    // blocks at the original ImageSpan offsets. Keep a sparse old-to-new offset map.
    private String appendChapter(StringBuilder result,String name,int original) throws IOException {
        Spanned parsed=parseChapter(name);
        String clean=parsed.toString().replace("\uFFFC","");
        String content=clean.trim();
        int leading=clean.indexOf(content);
        int copied=0,removed=0;
        ImageSpan[] spans=parsed.getSpans(0,parsed.length(),ImageSpan.class);
        Arrays.sort(spans,Comparator.comparingInt(parsed::getSpanStart));
        for (ImageSpan span:spans) {
            int at=Math.min(content.length(),Math.max(copied,parsed.getSpanStart(span)-removed++-leading));
            ZipEntry image=picture(name,span.getSource());
            if (image==null) continue;
            result.append(content,copied,at);
            copied=at;
            addPicture(result,image,original+at);
            if (at<content.length() && content.charAt(at)!='\n') {
                result.append('\n');
                legacyShifts.put(original+at,result.length()-original-at);
            }
        }
        result.append(content,copied,content.length());
        return content;
    }

    private void epub() throws Exception {
        XmlPullParser parser = xml("META-INF/container.xml");
        String path = null;
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.getEventType()==2 && "rootfile".equals(parser.getName())) {
                path = parser.getAttributeValue(null,"full-path");
                break;
            }
        }
        if (path==null) throw new IOException("EPUB 目录无效");
        ZipEntry root=resolve("",path);
        if (root!=null) path=root.getName();
        parser = xml(path);
        HashMap<String,String> paths = new HashMap<>();
        Set<String> bitmaps=new HashSet<>();
        ArrayList<String> spine = new ArrayList<>();
        while (parser.next()!=XmlPullParser.END_DOCUMENT) {
            if (parser.getEventType()!=XmlPullParser.START_TAG) continue;
            if ("item".equals(parser.getName())) {
                String id=parser.getAttributeValue(null,"id");
                paths.put(id,parser.getAttributeValue(null,"href"));
                String mime=parser.getAttributeValue(null,"media-type");
                if (mime!=null && mime.startsWith("image/") && !mime.equals("image/svg+xml")) bitmaps.add(id);
            }
            if ("itemref".equals(parser.getName())) spine.add(parser.getAttributeValue(null,"idref"));
        }
        StringBuilder result = new StringBuilder();
        int original=0;
        for (String id : spine) {
            ZipEntry item=resolve(path,paths.get(id));
            if (item==null) continue;
            int start=result.length();
            String content="";
            if (bitmaps.contains(id)) addPicture(result,item,original);
            else content=appendChapter(result,item.getName(),original);
            if (result.length()==start) continue;
            result.append("\n\n");
            if (content.isEmpty()) {
                chapter("插图 "+illustrations.size(),start);
                legacyShifts.put(original,result.length()-original);
            } else {
                chapter(content.substring(0,Math.min(55,content.length())).split("\n",2)[0],start);
                original+=content.length()+2;
            }
            if (result.length()>LIMIT) throw new IOException("EPUB 正文过大");
        }
        text = result.toString().trim();
        if (!hasIllustrations()) {
            zip.close();
            zip=null;
        }
    }

    boolean hasIllustrations() { return !illustrations.isEmpty(); }

    private int migrated(int position) {
        Map.Entry<Integer,Integer> change=legacyShifts.floorEntry(position);
        return change==null ? position : Math.min(text.length()-1,position+change.getValue());
    }

    void migratePositions(SharedPreferences prefs,String name) {
        if (!hasIllustrations()) return;
        String flag="epubImages"+name;
        if (prefs.getBoolean(flag,false)) return;
        SharedPreferences.Editor editor=prefs.edit();
        if (prefs.contains("pos"+name)) editor.putInt("pos"+name,migrated(prefs.getInt("pos"+name,0)));
        Set<String> marks=new HashSet<>();
        for (String mark:prefs.getStringSet("marks"+name,Collections.emptySet())) {
            marks.add(String.valueOf(migrated(Integer.parseInt(mark))));
        }
        editor.putStringSet("marks"+name,marks).putBoolean(flag,true).apply();
    }

    private static String mobi(byte[] data) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(data);
        int header = buf.getInt(78);
        int compression = buf.getShort(header)&65535;
        int count = buf.getShort(header+8)&65535;
        if (buf.getShort(header+12)!=0 || (compression!=1 && compression!=2)) throw new IOException("仅支持未加密 MOBI 及 PalmDOC 压缩");
        int length = buf.getInt(header+4);
        if (length<1 || length>LIMIT) throw new IOException("MOBI 长度无效或超过 16 MiB");
        byte[] out = new byte[length];
        int pos = 0;
        for (int i=1; i<=count && pos<length; i++) {
            int start = buf.getInt(78+i*8);
            int end = i+1<(buf.getShort(76)&65535) ? buf.getInt(86+i*8) : data.length;
            int base = pos;
            for (int j=start; j<end && pos<length && pos-base<4096; j++) {
                int c = data[j]&255;
                if (compression==1 || c==0 || (c>8 && c<128)) out[pos++]=(byte)c;
                else if (c<=8) {
                    while (c-->0 && pos<length) out[pos++]=data[++j];
                } else if (c>=192) {
                    out[pos++]=32;
                    if (pos<length) out[pos++]=(byte)(c^128);
                } else {
                    int pair = ((c&63)<<8) | (data[++j]&255);
                    int distance = pair>>3;
                    if (distance==0 || distance>pos-base) throw new IOException("MOBI 压缩数据无效");
                    for (int k=0; k<(pair&7)+3 && pos<length; k++) {
                        out[pos]=out[pos-distance];
                        pos++;
                    }
                }
            }
        }
        return plain(new String(out,0,pos,buf.getInt(header+28)==1252 ? "windows-1252" : "UTF-8"));
    }

    Bitmap render(int index, int width, int height) throws IOException {
        if (pdf!=null) {
            try (PdfRenderer.Page page = pdf.openPage(index)) {
                float scale = Math.min(width/(float)page.getWidth(),height/(float)page.getHeight());
                Bitmap bmp = Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)), Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                page.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bmp;
            }
        }
        return bitmap(images.get(index),4096,4096);
    }

    Bitmap illustration(int id,int width,int height) throws IOException {
        return bitmap(illustrations.get(id),Math.max(1,width),Math.max(1,height));
    }

    private Bitmap bitmap(ZipEntry item,int width,int height) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream in = zip.getInputStream(item)) { BitmapFactory.decodeStream(in,null,opts); }
        opts.inJustDecodeBounds = false;
        if (opts.outWidth<=0 || opts.outHeight<=0) return null;
        opts.inSampleSize = 1;
        while (Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>4096 ||
                (long)opts.outWidth*opts.outHeight/opts.inSampleSize/opts.inSampleSize>5000000 ||
                opts.outWidth/opts.inSampleSize/2>=width || opts.outHeight/opts.inSampleSize/2>=height) {
            opts.inSampleSize*=2;
        }
        try (InputStream in = zip.getInputStream(item)) { return BitmapFactory.decodeStream(in,null,opts); }
    }

    public void close() {
        if (pdf!=null) pdf.close();
        try { if (zip!=null) zip.close(); } catch (IOException ignored) {}
    }
}
