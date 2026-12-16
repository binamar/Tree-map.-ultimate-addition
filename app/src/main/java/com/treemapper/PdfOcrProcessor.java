package com.treemapper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDFont;
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory;
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public final class PdfOcrProcessor {
    public interface ProgressListener {
        void onProgress(String message);
    }

    public static final String LANG_BOTH = "ara+eng";
    public static final String LANG_ARABIC = "ara";
    public static final String LANG_ENGLISH = "eng";

    private static final String URL_ARA = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/ara.traineddata";
    private static final String URL_ENG = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata";
    private static final String URL_ARABIC_FONT = "https://github.com/notofonts/arabic/raw/main/fonts/NotoNaskhArabic/hinted/ttf/NotoNaskhArabic-Regular.ttf";

    private static final String[] SYSTEM_ARABIC_FONTS = {
            "/system/fonts/NotoNaskhArabic-Regular.ttf",
            "/system/fonts/NotoSansArabic-Regular.ttf",
            "/system/fonts/NotoNaskhArabicUI-Regular.ttf",
            "/system/fonts/NotoSansArabicUI-Regular.ttf",
            "/system/fonts/DroidNaskh-Regular.ttf"
    };

    private static final String[] SYSTEM_LATIN_FONTS = {
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/NotoSans-Regular.ttf",
            "/system/fonts/DroidSans.ttf"
    };

    private static boolean pdfBoxInitialized = false;

    public static final class OcrResult {
        public final String extractedText;
        public final File searchablePdfFile;
        public final int pageCount;

        public OcrResult(String extractedText, File searchablePdfFile, int pageCount) {
            this.extractedText = extractedText;
            this.searchablePdfFile = searchablePdfFile;
            this.pageCount = pageCount;
        }
    }

    private static final class WordBox {
        final String text;
        final int left, top, right, bottom;

        WordBox(String text, int left, int top, int right, int bottom) {
            this.text = text;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    private PdfOcrProcessor() {}

    public static synchronized void ensurePdfBox(Context ctx) {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(ctx.getApplicationContext());
            pdfBoxInitialized = true;
        }
    }

    public static File getTessDataDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "tessdata");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static boolean hasLanguageData(Context ctx, String langSpec) {
        File dir = getTessDataDir(ctx);
        for (String lang : langSpec.split("\\+")) {
            File f = new File(dir, lang.trim() + ".traineddata");
            if (!f.exists() || f.length() < 10000) return false;
        }
        return true;
    }

    public static void ensureLanguageData(Context ctx, String langSpec, ProgressListener listener) throws IOException {
        File dir = getTessDataDir(ctx);
        for (String raw : langSpec.split("\\+")) {
            String lang = raw.trim();
            File target = new File(dir, lang + ".traineddata");
            if (target.exists() && target.length() > 10000) continue;
            String url;
            if ("ara".equals(lang)) url = URL_ARA;
            else if ("eng".equals(lang)) url = URL_ENG;
            else throw new IOException("Missing traineddata: " + lang + ".traineddata");

            if (listener != null) {
                listener.onProgress("جاري تنزيل بيانات اللغة (" + lang + ")...");
            }
            downloadFile(url, target, lang, listener);
        }
    }

    public static void importTrainedData(Context ctx, Uri uri, String fileName) throws IOException {
        String clean = fileName;
        if (!clean.endsWith(".traineddata")) {
            throw new IOException("اختر ملف بامتداد .traineddata مثل ara.traineddata أو eng.traineddata");
        }
        File target = new File(getTessDataDir(ctx), clean);
        byte[] data = SafUtils.readAllBytes(ctx, uri);
        try (FileOutputStream fos = new FileOutputStream(target)) {
            fos.write(data);
        }
    }

    private static void downloadFile(String urlStr, File dest, String label, ProgressListener listener) throws IOException {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(60000);
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IOException("HTTP " + code + " while downloading " + label);
        }
        long total = conn.getContentLength();
        try (InputStream is = conn.getInputStream();
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            long done = 0;
            int n;
            long lastNotify = 0;
            while ((n = is.read(buf)) > 0) {
                fos.write(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (listener != null && now - lastNotify > 350) {
                    lastNotify = now;
                    if (total > 0) {
                        int pct = (int) ((done * 100L) / total);
                        listener.onProgress("تنزيل " + label + ": " + pct + "% (" + SafUtils.fmtBytes(done) + ")");
                    } else {
                        listener.onProgress("تنزيل " + label + ": " + SafUtils.fmtBytes(done));
                    }
                }
            }
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) {
            throw new IOException("Failed to save " + dest.getName());
        }
    }

    public static OcrResult process(
            Context ctx,
            Uri inputUri,
            String mimeType,
            String langSpec,
            boolean buildSearchablePdf,
            ProgressListener listener
    ) throws Exception {
        ensurePdfBox(ctx);
        ensureLanguageData(ctx, langSpec, listener);

        boolean isPdf = isPdfUri(ctx, inputUri, mimeType);
        String rootParent = ctx.getFilesDir().getAbsolutePath();

        TessBaseAPI tess = new TessBaseAPI();
        if (!tess.init(rootParent, langSpec)) {
            tess.recycle();
            throw new IOException("فشل تهيئة محرك OCR للغة: " + langSpec);
        }
        tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);

        PDDocument outDoc = buildSearchablePdf ? new PDDocument() : null;
        File outPdfFile = buildSearchablePdf ? new File(ctx.getCacheDir(), "treemapper_searchable.pdf") : null;
        if (outPdfFile != null && outPdfFile.exists()) outPdfFile.delete();

        StringBuilder allText = new StringBuilder();
        int totalPages = 0;

        try {
            PDFont arabicFont = outDoc != null ? loadArabicFont(ctx, outDoc, listener) : null;
            PDFont latinFont = outDoc != null ? loadLatinFont(outDoc) : null;

            if (isPdf) {
                List<String> nativePages = extractNativePages(ctx, inputUri);

                try (ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(inputUri, "r")) {
                    if (pfd == null) throw new IOException("تعذر فتح ملف PDF");
                    try (PdfRenderer renderer = new PdfRenderer(pfd)) {
                        totalPages = renderer.getPageCount();
                        for (int i = 0; i < totalPages; i++) {
                            if (listener != null) {
                                listener.onProgress("معالجة الصفحة " + (i + 1) + " من " + totalPages + " (" + langSpec + ")...");
                            }
                            Bitmap pageBmp;
                            int pageW;
                            int pageH;
                            try (PdfRenderer.Page page = renderer.openPage(i)) {
                                pageW = page.getWidth();
                                pageH = page.getHeight();
                                float scale = Math.min(2.5f, 2400f / Math.max(1, Math.max(pageW, pageH)));
                                if (scale < 1.25f) scale = 1.25f;
                                int bmpW = Math.max(1, Math.round(pageW * scale));
                                int bmpH = Math.max(1, Math.round(pageH * scale));
                                pageBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
                                pageBmp.eraseColor(Color.WHITE);
                                page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            }

                            PageOcrOutput ocrOut = recognizeBitmap(tess, pageBmp);
                            String nativeTxt = i < nativePages.size() ? nativePages.get(i).trim() : "";

                            allText.append("=== Page ").append(i + 1).append(" ===\n");
                            if (!ocrOut.fullText.isEmpty()) {
                                allText.append(ocrOut.fullText).append("\n");
                            } else if (!nativeTxt.isEmpty()) {
                                allText.append(nativeTxt).append("\n");
                            }
                            if (!nativeTxt.isEmpty() && !ocrOut.fullText.isEmpty()
                                    && nativeTxt.length() > ocrOut.fullText.length() * 1.4) {
                                allText.append("\n[Embedded PDF Text]\n").append(nativeTxt).append("\n");
                            }
                            allText.append("\n");

                            if (outDoc != null) {
                                appendSearchablePage(outDoc, pageBmp, pageW, pageH, ocrOut.words, arabicFont, latinFont);
                            }
                            pageBmp.recycle();
                        }
                    }
                }
            } else {
                totalPages = 1;
                if (listener != null) {
                    listener.onProgress("جاري قراءة الصورة وتشغيل OCR (" + langSpec + ")...");
                }
                Bitmap img = decodeScaledBitmap(ctx, inputUri, 2600);
                if (img == null) throw new IOException("تعذر قراءة الصورة");
                PageOcrOutput ocrOut = recognizeBitmap(tess, img);
                allText.append(ocrOut.fullText).append("\n");
                if (outDoc != null) {
                    float wPt = img.getWidth() * 0.75f;
                    float hPt = img.getHeight() * 0.75f;
                    appendSearchablePage(outDoc, img, wPt, hPt, ocrOut.words, arabicFont, latinFont);
                }
                img.recycle();
            }

            if (outDoc != null && outPdfFile != null) {
                if (listener != null) {
                    listener.onProgress("جاري حفظ ملف PDF النصي...");
                }
                outDoc.save(outPdfFile);
            }
        } finally {
            if (outDoc != null) {
                try {
                    outDoc.close();
                } catch (Exception ignored) {
                }
            }
            tess.recycle();
        }

        return new OcrResult(allText.toString().trim(), outPdfFile, totalPages);
    }

    private static final class PageOcrOutput {
        final String fullText;
        final List<WordBox> words;

        PageOcrOutput(String fullText, List<WordBox> words) {
            this.fullText = fullText;
            this.words = words;
        }
    }

    private static PageOcrOutput recognizeBitmap(TessBaseAPI tess, Bitmap bmp) {
        tess.setImage(bmp);
        String text = tess.getUTF8Text();
        if (text == null) text = "";
        List<WordBox> words = new ArrayList<>();
        ResultIterator it = tess.getResultIterator();
        if (it != null) {
            it.begin();
            do {
                String w = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                int[] box = it.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD);
                if (w != null && !w.trim().isEmpty() && box != null && box.length == 4) {
                    words.add(new WordBox(w.trim(), box[0], box[1], box[2], box[3]));
                }
            } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD));
        }
        tess.clear();
        return new PageOcrOutput(text.trim(), words);
    }

    private static void appendSearchablePage(
            PDDocument doc,
            Bitmap bmp,
            float pageW,
            float pageH,
            List<WordBox> words,
            PDFont arabicFont,
            PDFont latinFont
    ) throws IOException {
        PDPage page = new PDPage(new PDRectangle(pageW, pageH));
        doc.addPage(page);

        ByteArrayOutputStream jpegStream = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, jpegStream);
        PDImageXObject bg = JPEGFactory.createFromStream(doc, new ByteArrayInputStream(jpegStream.toByteArray()));

        int bmpW = Math.max(1, bmp.getWidth());
        int bmpH = Math.max(1, bmp.getHeight());

        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.drawImage(bg, 0, 0, pageW, pageH);

            cs.setRenderingMode(RenderingMode.NEITHER);
            for (WordBox wb : words) {
                float xPt = (wb.left / (float) bmpW) * pageW;
                float boxHPt = Math.max(4f, ((wb.bottom - wb.top) / (float) bmpH) * pageH);
                float yPt = pageH - ((wb.bottom / (float) bmpH) * pageH) + (boxHPt * 0.15f);
                float fontSize = Math.max(4f, Math.min(72f, boxHPt * 0.85f));

                PDFont chosen = containsArabic(wb.text) && arabicFont != null ? arabicFont : latinFont;
                String safeText = filterEncodable(chosen, wb.text);
                if (safeText.isEmpty() && chosen != latinFont) {
                    chosen = latinFont;
                    safeText = filterEncodable(chosen, wb.text);
                }
                if (safeText.isEmpty()) continue;

                try {
                    cs.beginText();
                    cs.setFont(chosen, fontSize);
                    cs.newLineAtOffset(xPt, yPt);
                    cs.showText(safeText);
                    cs.endText();
                } catch (Exception ignored) {
                    try {
                        cs.endText();
                    } catch (Exception ignored2) {
                    }
                }
            }
        }
    }

    private static List<String> extractNativePages(Context ctx, Uri pdfUri) {
        List<String> pages = new ArrayList<>();
        try (InputStream is = ctx.getContentResolver().openInputStream(pdfUri)) {
            if (is == null) return pages;
            try (PDDocument doc = PDDocument.load(is)) {
                int count = doc.getNumberOfPages();
                PDFTextStripper stripper = new PDFTextStripper();
                for (int p = 1; p <= count; p++) {
                    stripper.setStartPage(p);
                    stripper.setEndPage(p);
                    String txt = stripper.getText(doc);
                    pages.add(txt != null ? txt : "");
                }
            }
        } catch (Exception ignored) {
        }
        return pages;
    }

    private static PDFont loadArabicFont(Context ctx, PDDocument doc, ProgressListener listener) {
        for (String path : SYSTEM_ARABIC_FONTS) {
            File f = new File(path);
            if (f.exists() && f.canRead()) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    return PDType0Font.load(doc, fis);
                } catch (Exception ignored) {
                }
            }
        }
        File fontsDir = new File(ctx.getFilesDir(), "fonts");
        if (!fontsDir.exists()) fontsDir.mkdirs();
        File cached = new File(fontsDir, "NotoNaskhArabic-Regular.ttf");
        if (!cached.exists() || cached.length() < 10000) {
            try {
                if (listener != null) listener.onProgress("جاري تنزيل خط عربي للـ PDF...");
                downloadFile(URL_ARABIC_FONT, cached, "Arabic Font", listener);
            } catch (Exception ignored) {
            }
        }
        if (cached.exists() && cached.length() > 10000) {
            try (FileInputStream fis = new FileInputStream(cached)) {
                return PDType0Font.load(doc, fis);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static PDFont loadLatinFont(PDDocument doc) {
        for (String path : SYSTEM_LATIN_FONTS) {
            File f = new File(path);
            if (f.exists() && f.canRead()) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    return PDType0Font.load(doc, fis);
                } catch (Exception ignored) {
                }
            }
        }
        return PDType1Font.HELVETICA;
    }

    private static boolean containsArabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x0600 && c <= 0x06FF) || (c >= 0x0750 && c <= 0x077F)
                    || (c >= 0x08A0 && c <= 0x08FF) || (c >= 0xFB50 && c <= 0xFEFF)) {
                return true;
            }
        }
        return false;
    }

    private static String filterEncodable(PDFont font, String s) {
        if (font == null || s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != '\t') continue;
            String ch = String.valueOf(c);
            try {
                font.encode(ch);
                sb.append(c);
            } catch (Exception ignored) {
            }
        }
        return sb.toString();
    }

    private static boolean isPdfUri(Context ctx, Uri uri, String mimeType) {
        if ("application/pdf".equalsIgnoreCase(mimeType)) return true;
        String resolved = ctx.getContentResolver().getType(uri);
        if ("application/pdf".equalsIgnoreCase(resolved)) return true;
        String name = SafUtils.getDisplayName(ctx, uri).toLowerCase();
        return name.endsWith(".pdf");
    }

    private static Bitmap decodeScaledBitmap(Context ctx, Uri uri, int maxDim) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int sample = 1;
        while ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(is, null, opts);
        }
    }
}
