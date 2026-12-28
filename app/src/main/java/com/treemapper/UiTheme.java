package com.treemapper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Random;

/**
 * Realistic natural-material theme for TreeMapper Ultimate:
 * procedural paper grain + topographic contours, walnut wood header,
 * beveled card/button surfaces, soft elevation shadows, a dark
 * "field console" preview and hand-drawn canvas icons.
 */
final class UiTheme {
    private UiTheme() {}

    static final int C_PAPER = 0xFFF4EDDF;
    static final int C_INK = 0xFF22302A;
    static final int C_MUTED = 0xFF5E6C63;
    static final int C_FOREST = 0xFF235B3D;
    static final int C_FOREST_DARK = 0xFF153826;
    static final int C_WOOD_DARK = 0xFF2B1C11;
    static final int C_AMBER = 0xFFC9923F;

    static final int ICON_FOLDER = 1;
    static final int ICON_PLAY = 2;
    static final int ICON_COPY = 3;
    static final int ICON_SAVE = 4;
    static final int ICON_CLOSE = 5;
    static final int ICON_PDF = 6;
    static final int ICON_IMAGE = 7;
    static final int ICON_CONVERT = 8;
    static final int ICON_ARCHIVE = 9;
    static final int ICON_UNPACK = 10;
    static final int ICON_TXT = 11;
    static final int ICON_SCAN = 12;
    static final int ICON_CHEVRON = 13;

    private static Bitmap noiseTile;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static int mix(int c1, int c2, float t) {
        float inv = 1f - t;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * t);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * t);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * t);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * t);
        return Color.argb(a, r, g, b);
    }

    static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    static int lighten(int color, float f) {
        return mix(color, 0xFFFFFFFF, f);
    }

    static int darken(int color, float f) {
        return mix(color, 0xFF000000, f);
    }

    // ============================================================
    //  Procedural textures
    // ============================================================

    private static Bitmap noiseTile(Context ctx) {
        if (noiseTile != null) return noiseTile;
        int size = Math.max(96, dp(ctx, 128));
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] px = new int[size * size];
        Random rnd = new Random(0x7A2E51);
        for (int i = 0; i < px.length; i++) {
            int v = rnd.nextInt(256);
            int a = rnd.nextInt(16);
            int col = v > 128 ? 255 : 0;
            px[i] = (a << 24) | (col << 16) | (col << 8) | col;
        }
        b.setPixels(px, 0, size, 0, 0, size, size);
        Canvas c = new Canvas(b);
        Paint fiber = new Paint(Paint.ANTI_ALIAS_FLAG);
        fiber.setStyle(Paint.Style.STROKE);
        fiber.setStrokeWidth(1f);
        for (int i = 0; i < size / 6; i++) {
            float x = rnd.nextFloat() * size;
            float y = rnd.nextFloat() * size;
            float len = 8f + rnd.nextFloat() * size * 0.2f;
            float dy = (rnd.nextFloat() - 0.5f) * 6f;
            fiber.setColor(rnd.nextBoolean() ? 0x12000000 : 0x14FFFFFF);
            c.drawLine(x, y, x + len, y + dy, fiber);
        }
        noiseTile = b;
        return b;
    }

    abstract static class CachedBitmapDrawable extends Drawable {
        final Context ctx;
        private Bitmap cache;
        private int cw, ch;
        private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
        private int alpha = 255;

        CachedBitmapDrawable(Context c) {
            this.ctx = c.getApplicationContext();
        }

        protected abstract Bitmap render(int w, int h);

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int w = b.width(), h = b.height();
            if (cache == null || cw != w || ch != h) {
                cache = render(w, h);
                cw = w;
                ch = h;
            }
            blit.setAlpha(alpha);
            canvas.drawBitmap(cache, null, b, blit);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            blit.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Warm paper background with fiber grain, topographic contours and soft light. */
    static final class PaperDrawable extends CachedBitmapDrawable {
        PaperDrawable(Context c) {
            super(c);
        }

        @Override
        protected Bitmap render(int w, int h) {
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h,
                    0xFFFBF7EE, 0xFFEDE4D2, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);

            p.setShader(new RadialGradient(w * 0.16f, -h * 0.04f, Math.max(w, h) * 0.9f,
                    0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);

            // topographic contour lines
            Path path = new Path();
            int step = Math.max(dp(ctx, 36), 1);
            for (int i = 0; i < 10; i++) {
                float baseY = h * (0.05f + i * 0.108f);
                float amp = dp(ctx, 16) + (i % 3) * dp(ctx, 9);
                float freq = 2.7f + i * 0.37f;
                path.reset();
                path.moveTo(-dp(ctx, 10), baseY);
                for (float x = 0; x <= w + step; x += step) {
                    float t = x / (float) Math.max(w, 1);
                    float y = baseY + (float) Math.sin(t * freq * Math.PI * 2f + i * 1.3f) * amp
                            + (float) Math.sin(t * 7.3f + i * 0.6f) * amp * 0.32f;
                    path.lineTo(x, y);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, dp(ctx, 0.9f)));
                p.setColor(i % 2 == 0 ? 0x142A5B40 : 0x107B5E35);
                c.drawPath(path, p);
            }

            // map contour rings in the corner
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0x134A7A5A);
            p.setStrokeWidth(dp(ctx, 1.2f));
            float cx = w * 0.87f, cy = h * 0.9f;
            for (int r = 1; r <= 4; r++) {
                c.drawCircle(cx, cy, dp(ctx, 18) * r, p);
            }

            // fiber / grain tile
            p.setStyle(Paint.Style.FILL);
            p.setShader(new BitmapShader(noiseTile(ctx), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            // gentle vignette
            p.setShader(new RadialGradient(w * 0.5f, h * 0.42f, Math.max(w, h) * 0.78f,
                    0x00000000, 0x2B3B2A18, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            return bm;
        }
    }

    /** Walnut wood header with grain, knots, sheen, shadow and a gold inlay strip. */
    static final class WoodDrawable extends CachedBitmapDrawable {
        WoodDrawable(Context c) {
            super(c);
        }

        @Override
        protected Bitmap render(int w, int h) {
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h,
                    0xFF6A4830, 0xFF38241A, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);

            // long grain bands
            Random rnd = new Random(4242);
            float rowH = Math.max(dp(ctx, 2.2f), 1f);
            float xStep = Math.max(dp(ctx, 28), 1);
            Path path = new Path();
            p.setStyle(Paint.Style.STROKE);
            for (float y = -rowH; y < h; y += rowH) {
                float amp = dp(ctx, 0.8f) + rnd.nextFloat() * dp(ctx, 2.2f);
                float freq = 1.5f + rnd.nextFloat() * 2.2f;
                path.reset();
                path.moveTo(0, y);
                for (float x = 0; x <= w + xStep; x += xStep) {
                    float t = x / (float) Math.max(w, 1);
                    float yy = y + (float) Math.sin(t * freq * Math.PI * 2f + rnd.nextFloat() * 0.15f) * amp
                            + (float) Math.sin(x * 0.017f + y * 0.05f) * amp * 0.45f;
                    path.lineTo(x, yy);
                }
                boolean light = rnd.nextInt(3) != 0;
                int col = light ? lighten(0x6A4830, 0.26f) : darken(0x38241A, 0.35f);
                p.setColor(alpha(col, 18 + rnd.nextInt(44)));
                p.setStrokeWidth(dp(ctx, 0.6f + rnd.nextFloat() * 1.8f));
                c.drawPath(path, p);
            }

            // knots
            for (int k = 0; k < 2; k++) {
                float kx = w * (k == 0 ? 0.86f : 0.12f);
                float ky = h * (k == 0 ? 0.42f : 0.72f);
                for (int r = 1; r <= 4; r++) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(alpha(0xFF2A1A0E, 26));
                    p.setStrokeWidth(dp(ctx, 1f));
                    c.drawOval(kx - r * dp(ctx, 5.5f), ky - r * dp(ctx, 2.2f),
                            kx + r * dp(ctx, 5.5f), ky + r * dp(ctx, 2.2f), p);
                }
            }

            // side sheen + top light + bottom shade
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x26FFFFFF, 0x00FFFFFF, 0x00000000, 0x33000000},
                    new float[]{0f, 0.24f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                    0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new LinearGradient(0, Math.max(0, h - dp(ctx, 26)), 0, h,
                    0x00000000, 0x66000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);

            p.setShader(new BitmapShader(noiseTile(ctx), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            // bottom gold inlay strip with a soft lip shadow
            float strip = Math.max(dp(ctx, 3f), 2f);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0xFF7E5A2A, 0xFFE6BE78, 0xFFB98A44, 0xFFE6BE78, 0xFF7E5A2A},
                    null, Shader.TileMode.CLAMP));
            c.drawRect(0, h - strip, w, h, p);
            p.setShader(null);
            p.setColor(0x33000000);
            c.drawRect(0, h - strip - dp(ctx, 2), w, h - strip, p);
            return bm;
        }
    }

    /** Dark "field console" surface for the preview area. */
    static final class ConsoleDrawable extends CachedBitmapDrawable {
        private final float radiusPx;

        ConsoleDrawable(Context c) {
            super(c);
            radiusPx = dp(c, 16);
        }

        @Override
        protected Bitmap render(int w, int h) {
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            RectF r = new RectF(0, 0, w, h);
            float rRad = Math.min(radiusPx, Math.min(w, h) / 2f);
            Path clip = new Path();
            clip.addRoundRect(r, rRad, rRad, Path.Direction.CW);
            c.save();
            c.clipPath(clip);

            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h,
                    0xFF1D2823, 0xFF0C1310, Shader.TileMode.CLAMP));
            c.drawRect(r, p);

            p.setShader(new RadialGradient(w * 0.12f, 0, Math.max(w, h) * 0.65f,
                    0x18FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(r, p);

            // faint engineering grid
            p.setShader(null);
            p.setColor(0x0AFFFFFF);
            p.setStrokeWidth(1f);
            float grid = Math.max(dp(ctx, 22), 1);
            for (float x = grid; x < w; x += grid) {
                c.drawLine(x, 0, x, h, p);
            }
            for (float y = grid; y < h; y += grid) {
                c.drawLine(0, y, w, y, p);
            }

            p.setShader(new BitmapShader(noiseTile(ctx), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            c.drawRect(r, p);
            p.setShader(null);

            // top inner shadow
            p.setShader(new LinearGradient(0, 0, 0, dp(ctx, 16),
                    0x8C000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, dp(ctx, 16), p);
            p.setShader(null);
            c.restore();

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(dp(ctx, 1.2f), 1f));
            p.setColor(0xFF3A4C43);
            c.drawRoundRect(new RectF(0.6f, 0.6f, w - 0.6f, h - 0.6f), rRad, rRad, p);
            return bm;
        }
    }

    /** Beveled rounded surface with vertical gradient, top gloss and border. */
    static final class BevelDrawable extends Drawable {
        private final float radius;
        private final int topColor, bottomColor, borderColor;
        private final float borderWidth;
        private final int gloss;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private int alpha = 255;

        BevelDrawable(float radiusPx, int top, int bottom, int border, float borderPx, int glossAlpha) {
            this.radius = radiusPx;
            this.topColor = top;
            this.bottomColor = bottom;
            this.borderColor = border;
            this.borderWidth = borderPx;
            this.gloss = glossAlpha;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float inset = borderWidth / 2f;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                    topColor, bottomColor, Shader.TileMode.CLAMP));
            paint.setAlpha(alpha);
            canvas.drawRoundRect(rect, r, r, paint);

            canvas.save();
            Path clip = new Path();
            clip.addRoundRect(rect, r, r, Path.Direction.CW);
            canvas.clipPath(clip);
            paint.setShader(null);
            if (gloss > 0) {
                paint.setShader(new LinearGradient(0, rect.top, 0, rect.top + rect.height() * 0.55f,
                        Color.argb(gloss, 255, 255, 255), 0x00FFFFFF, Shader.TileMode.CLAMP));
                paint.setAlpha(255);
                canvas.drawRect(rect, paint);
            }
            paint.setShader(new LinearGradient(0, rect.bottom - Math.max(2f, rect.height() * 0.28f), 0, rect.bottom,
                    0x00000000, 0x20000000, Shader.TileMode.CLAMP));
            paint.setAlpha(alpha);
            canvas.drawRect(rect, paint);
            paint.setShader(null);
            canvas.restore();

            if (borderWidth > 0f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(borderWidth);
                paint.setShader(null);
                paint.setColor(borderColor);
                paint.setAlpha(alpha);
                canvas.drawRoundRect(rect, r, r, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            float r = Math.min(radius, Math.min(b.width(), b.height()) / 2f);
            outline.setRoundRect(b, Math.max(0f, r));
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ============================================================
    //  Canvas icons
    // ============================================================

    private static Shader vGrad(int top, int bottom) {
        return new LinearGradient(0, 2, 0, 22, top, bottom, Shader.TileMode.CLAMP);
    }

    private static BitmapDrawable iconSized(Context c, int kind, int tint, float dpSize) {
        int px = Math.max(8, dp(c, dpSize));
        Bitmap bm = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        float s = px / 24f;
        cv.scale(s, s);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        switch (kind) {
            case ICON_FOLDER:
                drawFolder(cv, p, tint);
                break;
            case ICON_PLAY:
                drawPlay(cv, p, tint);
                break;
            case ICON_COPY:
                drawCopy(cv, p, tint);
                break;
            case ICON_SAVE:
                drawSave(cv, p, tint);
                break;
            case ICON_CLOSE:
                drawClose(cv, p, tint);
                break;
            case ICON_PDF:
                drawPdf(cv, p);
                break;
            case ICON_IMAGE:
                drawImage(cv, p);
                break;
            case ICON_CONVERT:
                drawConvert(cv, p, tint);
                break;
            case ICON_ARCHIVE:
                drawArchive(cv, p, tint);
                break;
            case ICON_UNPACK:
                drawUnpack(cv, p, tint);
                break;
            case ICON_TXT:
                drawTxt(cv, p);
                break;
            case ICON_SCAN:
                drawScan(cv, p, tint);
                break;
            case ICON_CHEVRON:
                drawChevron(cv, p, tint);
                break;
            default:
                break;
        }
        return new BitmapDrawable(c.getResources(), bm);
    }

    private static void drawFolder(Canvas cv, Paint p, int tint) {
        int hi = lighten(tint, 0.30f), lo = darken(tint, 0.22f), edge = darken(tint, 0.5f);
        Path back = new Path();
        back.moveTo(2.2f, 6.8f);
        back.lineTo(2.2f, 19.2f);
        back.quadTo(2.2f, 20.6f, 3.6f, 20.6f);
        back.lineTo(20.4f, 20.6f);
        back.quadTo(21.8f, 20.6f, 21.8f, 19.2f);
        back.lineTo(21.8f, 9.6f);
        back.quadTo(21.8f, 8.2f, 20.4f, 8.2f);
        back.lineTo(11.4f, 8.2f);
        back.lineTo(9.5f, 5.4f);
        back.quadTo(9.1f, 4.8f, 8.2f, 4.8f);
        back.lineTo(3.8f, 4.8f);
        back.quadTo(2.2f, 4.8f, 2.2f, 6.4f);
        back.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(vGrad(hi, lo));
        cv.drawPath(back, p);
        RectF front = new RectF(2.2f, 9.8f, 21.8f, 20.6f);
        cv.drawRoundRect(front, 1.6f, 1.6f, p);
        p.setShader(new LinearGradient(0, 9.8f, 0, 14f, 0x59FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawRoundRect(front, 1.6f, 1.6f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.1f);
        p.setColor(alpha(edge, 150));
        cv.drawPath(back, p);
        cv.drawRoundRect(front, 1.6f, 1.6f, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawPlay(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 3, 0, 21,
                alpha(tint, 48), alpha(tint, 18), Shader.TileMode.CLAMP));
        cv.drawCircle(12, 12, 9.2f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(alpha(tint, 225));
        cv.drawCircle(12, 12, 9.2f, p);
        Path tri = new Path();
        tri.moveTo(9.4f, 7.4f);
        tri.lineTo(17f, 12f);
        tri.lineTo(9.4f, 16.6f);
        tri.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(vGrad(lighten(tint, 0.25f), tint));
        cv.drawPath(tri, p);
        p.setShader(null);
    }

    private static void drawCopy(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(alpha(tint, 145));
        RectF back = new RectF(4.2f, 4.2f, 14.6f, 17.4f);
        cv.drawRoundRect(back, 2.1f, 2.1f, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(vGrad(lighten(tint, 0.18f), tint));
        RectF front = new RectF(8f, 7f, 20.2f, 20.6f);
        cv.drawRoundRect(front, 2.2f, 2.2f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.3f);
        p.setColor(alpha(darken(tint, 0.35f), 115));
        cv.drawLine(11f, 12.2f, 17.2f, 12.2f, p);
        cv.drawLine(11f, 15.4f, 17.2f, 15.4f, p);
    }

    private static void drawSave(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(vGrad(lighten(tint, 0.22f), tint));
        Path a = new Path();
        a.moveTo(10.5f, 2.6f);
        a.lineTo(13.5f, 2.6f);
        a.lineTo(13.5f, 10.6f);
        a.lineTo(17.2f, 10.6f);
        a.lineTo(12f, 16.6f);
        a.lineTo(6.8f, 10.6f);
        a.lineTo(10.5f, 10.6f);
        a.close();
        cv.drawPath(a, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.9f);
        p.setColor(tint);
        Path tray = new Path();
        tray.moveTo(3.6f, 15.4f);
        tray.lineTo(3.6f, 19.4f);
        tray.quadTo(3.6f, 20.8f, 5f, 20.8f);
        tray.lineTo(19f, 20.8f);
        tray.quadTo(20.4f, 20.8f, 20.4f, 19.4f);
        tray.lineTo(20.4f, 15.4f);
        cv.drawPath(tray, p);
    }

    private static void drawClose(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha(tint, 38));
        cv.drawCircle(12, 12, 9.4f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.1f);
        p.setColor(tint);
        cv.drawLine(7.8f, 7.8f, 16.2f, 16.2f, p);
        cv.drawLine(16.2f, 7.8f, 7.8f, 16.2f, p);
    }

    private static void sheet(Canvas cv, Paint p) {
        Path d = new Path();
        d.moveTo(5f, 2.4f);
        d.lineTo(13.6f, 2.4f);
        d.lineTo(19f, 7.8f);
        d.lineTo(19f, 21.6f);
        d.lineTo(5f, 21.6f);
        d.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 2, 0, 22,
                0xFFFFFEF9, 0xFFE9DFCB, Shader.TileMode.CLAMP));
        cv.drawPath(d, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.1f);
        p.setColor(0xFFB3A48A);
        cv.drawPath(d, p);
        Path fold = new Path();
        fold.moveTo(13.6f, 2.4f);
        fold.lineTo(13.6f, 7.8f);
        fold.lineTo(19f, 7.8f);
        fold.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFD8CCB4);
        cv.drawPath(fold, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFB3A48A);
        cv.drawLine(13.6f, 2.4f, 13.6f, 7.8f, p);
        cv.drawLine(13.6f, 7.8f, 19f, 7.8f, p);
    }

    private static void drawPdf(Canvas cv, Paint p) {
        sheet(cv, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(0xFFA79B84);
        cv.drawLine(7.4f, 10.4f, 15.8f, 10.4f, p);
        cv.drawLine(7.4f, 12.5f, 13.8f, 12.5f, p);
        RectF band = new RectF(6.4f, 14.2f, 17.6f, 19.2f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 14, 0, 19,
                0xFFE05A54, 0xFFA3302B, Shader.TileMode.CLAMP));
        cv.drawRoundRect(band, 1.1f, 1.1f, p);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(3.9f);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText("PDF", 12f, 18.0f, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(null);
    }

    private static void drawTxt(Canvas cv, Paint p) {
        sheet(cv, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(0xFF557C66);
        cv.drawLine(7.5f, 11.2f, 16.5f, 11.2f, p);
        cv.drawLine(7.5f, 14.6f, 16.5f, 14.6f, p);
        cv.drawLine(7.5f, 18.0f, 13.5f, 18.0f, p);
    }

    private static void drawImage(Canvas cv, Paint p) {
        RectF f = new RectF(2.8f, 4.2f, 21.2f, 19.8f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 4, 0, 20,
                0xFFFFFDF7, 0xFFE7DCC7, Shader.TileMode.CLAMP));
        cv.drawRoundRect(f, 2.4f, 2.4f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.3f);
        p.setColor(0xFFB3A48A);
        cv.drawRoundRect(f, 2.4f, 2.4f, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(16.3f, 8.4f, 2.2f, 0xFFFFE08A, 0xFFD9942F, Shader.TileMode.CLAMP));
        cv.drawCircle(16.3f, 8.4f, 2.1f, p);
        Path m = new Path();
        m.moveTo(4.4f, 18.2f);
        m.lineTo(9.6f, 11.8f);
        m.lineTo(12.8f, 15.2f);
        m.lineTo(15.2f, 12.8f);
        m.lineTo(19.8f, 18.2f);
        m.close();
        p.setShader(new LinearGradient(0, 11, 0, 19,
                0xFF4E8F68, 0xFF24583D, Shader.TileMode.CLAMP));
        cv.drawPath(m, p);
        Path cap = new Path();
        cap.moveTo(9.6f, 11.8f);
        cap.lineTo(11.2f, 13.6f);
        cap.lineTo(10.3f, 14.2f);
        cap.lineTo(9.6f, 13.4f);
        cap.lineTo(8.8f, 14.2f);
        cap.lineTo(8.1f, 13.5f);
        cap.close();
        p.setShader(null);
        p.setColor(0xFFF6F1E4);
        cv.drawPath(cap, p);
    }

    private static void drawConvert(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.1f);
        p.setColor(tint);
        p.setShader(null);
        cv.drawLine(4.4f, 8.4f, 18.6f, 8.4f, p);
        Path h1 = new Path();
        h1.moveTo(14.8f, 4.6f);
        h1.lineTo(19.2f, 8.4f);
        h1.lineTo(14.8f, 12.2f);
        cv.drawPath(h1, p);
        cv.drawLine(19.6f, 15.6f, 5.4f, 15.6f, p);
        Path h2 = new Path();
        h2.moveTo(9.2f, 11.8f);
        h2.lineTo(4.8f, 15.6f);
        h2.lineTo(9.2f, 19.4f);
        cv.drawPath(h2, p);
    }

    private static void drawArchive(Canvas cv, Paint p, int tint) {
        RectF body = new RectF(4.2f, 9.4f, 19.8f, 20.4f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 9, 0, 21,
                lighten(tint, 0.18f), darken(tint, 0.18f), Shader.TileMode.CLAMP));
        cv.drawRoundRect(body, 1.6f, 1.6f, p);
        RectF lid = new RectF(2.8f, 5.2f, 21.2f, 9.8f);
        p.setShader(new LinearGradient(0, 5, 0, 10,
                lighten(tint, 0.36f), tint, Shader.TileMode.CLAMP));
        cv.drawRoundRect(lid, 1.5f, 1.5f, p);
        p.setShader(null);
        p.setColor(0xFFE7BC71);
        cv.drawRect(10.6f, 5.2f, 13.4f, 20.4f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(alpha(darken(tint, 0.5f), 170));
        cv.drawRoundRect(lid, 1.5f, 1.5f, p);
        cv.drawRoundRect(body, 1.6f, 1.6f, p);
        cv.drawLine(10.6f, 5.2f, 10.6f, 20.4f, p);
        cv.drawLine(13.4f, 5.2f, 13.4f, 20.4f, p);
    }

    private static void drawUnpack(Canvas cv, Paint p, int tint) {
        Path box = new Path();
        box.moveTo(4.6f, 10.4f);
        box.lineTo(19.4f, 10.4f);
        box.lineTo(19.4f, 20.2f);
        box.lineTo(4.6f, 20.2f);
        box.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 10, 0, 20,
                lighten(tint, 0.16f), darken(tint, 0.16f), Shader.TileMode.CLAMP));
        cv.drawPath(box, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(tint);
        cv.drawPath(box, p);
        cv.drawLine(12f, 15.4f, 12f, 3.4f, p);
        Path h = new Path();
        h.moveTo(8.2f, 7.2f);
        h.lineTo(12f, 3.2f);
        h.lineTo(15.8f, 7.2f);
        cv.drawPath(h, p);
    }

    private static void drawScan(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.9f);
        p.setColor(tint);
        p.setShader(null);
        cv.drawLine(3.5f, 8.5f, 3.5f, 4.5f, p);
        cv.drawLine(3.5f, 4.5f, 7.5f, 4.5f, p);
        cv.drawLine(16.5f, 4.5f, 20.5f, 4.5f, p);
        cv.drawLine(20.5f, 4.5f, 20.5f, 8.5f, p);
        cv.drawLine(3.5f, 15.5f, 3.5f, 19.5f, p);
        cv.drawLine(3.5f, 19.5f, 7.5f, 19.5f, p);
        cv.drawLine(16.5f, 19.5f, 20.5f, 19.5f, p);
        cv.drawLine(20.5f, 19.5f, 20.5f, 15.5f, p);
        p.setShader(new LinearGradient(4f, 0, 20f, 0,
                new int[]{0x00E0A146, 0xFFE7A94B, 0x00E0A146},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        cv.drawLine(5f, 12f, 19f, 12f, p);
        p.setShader(null);
    }

    private static void drawChevron(Canvas cv, Paint p, int tint) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.2f);
        p.setShader(null);
        p.setColor(tint);
        Path c = new Path();
        c.moveTo(6.5f, 9.5f);
        c.lineTo(12f, 15f);
        c.lineTo(17.5f, 9.5f);
        cv.drawPath(c, p);
    }

    // ============================================================
    //  View styling
    // ============================================================

    static void roundOutline(View v, float radiusDp) {
        final float r = dp(v.getContext(), radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
    }

    private static StateListDrawable buttonStates(Context c, int top, int bottom,
                                                  int border, float radiusDp, int gloss) {
        StateListDrawable sl = new StateListDrawable();
        int r = dp(c, radiusDp);
        float bw = Math.max(dp(c, 1f), 1f);
        sl.addState(new int[]{-android.R.attr.state_enabled},
                new BevelDrawable(r, 0xFFDED6C6, 0xFFCEC4B0, 0xFFBEB199, bw, 0));
        sl.addState(new int[]{android.R.attr.state_pressed},
                new BevelDrawable(r, darken(top, 0.10f), darken(bottom, 0.12f), border, bw, 0));
        sl.addState(new int[]{},
                new BevelDrawable(r, top, bottom, border, bw, gloss));
        return sl;
    }

    private static Drawable ripple(Context c, Drawable content, int rippleColor, float radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    private static void applyBase(Button b, Context c, float textSize, ColorStateList colors,
                                  Drawable bg, int iconKind, int iconTint, float iconSizeDp,
                                  int padH, int padV, float elevationDp, float radiusDp) {
        b.setAllCaps(false);
        b.setLetterSpacing(0f);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(colors);
        b.setBackground(bg);
        b.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(dp(c, 2), 1f);
        b.setElevation(dp(c, elevationDp));
        b.setStateListAnimator(null);
        roundOutline(b, radiusDp);
        if (iconKind > 0) {
            Drawable d = iconSized(c, iconKind, iconTint, iconSizeDp);
            b.setCompoundDrawablesRelative(d, null, null, null);
            b.setCompoundDrawablePadding(dp(c, 7));
        } else {
            b.setCompoundDrawablesRelative(null, null, null, null);
        }
    }

    private static ColorStateList primaryTextColors() {
        return new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xFF8B8474, 0xFFFFFFFF});
    }

    private static ColorStateList darkTextColors() {
        return new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xFF9A9487, C_INK});
    }

    static void stylePrimary(Button b, Context c, int iconKind) {
        Drawable bg = ripple(c, buttonStates(c, 0xFF3E8E62, 0xFF1D5338, 0xFF153F2A, 18f, 36),
                0x40FFFFFF, 18f);
        applyBase(b, c, 15f, primaryTextColors(), bg, iconKind, 0xFFFFFFFF, 20f,
                16, 14, 3f, 18f);
        b.setMinHeight(dp(c, 52));
    }

    static void stylePick(Button b, Context c, int iconKind) {
        Drawable bg = ripple(c, buttonStates(c, 0xFFFEFBF4, 0xFFEDE3CF, 0xFFC9B692, 16f, 40),
                0x2E6B4A22, 16f);
        applyBase(b, c, 14f, darkTextColors(), bg, iconKind, 0xFF6B4A2A, 19f,
                16, 13, 2f, 16f);
        b.setMinHeight(dp(c, 50));
    }

    static void styleRow(Button b, Context c, int iconKind) {
        Drawable bg = ripple(c, buttonStates(c, 0xFFFCF7EC, 0xFFEADFC9, 0xFFCDBD9F, 12f, 28),
                0x266B4A22, 12f);
        applyBase(b, c, 12f, darkTextColors(), bg, iconKind, 0xFF4C3A28, 15f,
                8, 10, 1.5f, 12f);
        b.setMinHeight(dp(c, 44));
    }

    static void styleGhost(Button b, Context c, int iconKind) {
        Drawable bg = ripple(c, buttonStates(c, 0xFFF5EDDD, 0xFFE8DDC6, 0xFFD3C4A8, 12f, 12),
                0x266B4A22, 12f);
        ColorStateList colors = new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xFFA49B8A, 0xFF76482A});
        applyBase(b, c, 12.5f, colors, bg, iconKind, 0xFF76482A, 16f,
                10, 10, 0f, 12f);
        b.setMinHeight(dp(c, 44));
    }

    static void styleTab(Button b, Context c, boolean active) {
        b.setAllCaps(false);
        b.setLetterSpacing(0f);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(active ? 0xFFFFFFFF : 0xFF3C4841);
        if (active) {
            Drawable bg = ripple(c, buttonStates(c, 0xFF34795A, 0xFF1C4C34, 0xFF153B28, 13f, 38),
                    0x38FFFFFF, 13f);
            b.setBackground(bg);
            b.setElevation(dp(c, 2.5f));
        } else {
            Drawable bg = ripple(c, buttonStates(c, 0xFFF9F3E6, 0xFFE8DDC6, 0xFFD2C3A8, 13f, 22),
                    0x246B4A22, 13f);
            b.setBackground(bg);
            b.setElevation(dp(c, 0.8f));
        }
        b.setPadding(dp(c, 3), dp(c, 10), dp(c, 3), dp(c, 10));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        b.setLineSpacing(dp(c, 1), 1f);
        b.setStateListAnimator(null);
        roundOutline(b, 13f);
    }

    static void styleInput(EditText e, Context c) {
        float r = dp(c, 12);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused},
                new BevelDrawable(r, 0xFFFFFFFF, 0xFFF6F0E4, 0xFF3F875E, dp(c, 1.7f), 0));
        sl.addState(new int[]{-android.R.attr.state_enabled},
                new BevelDrawable(r, 0xFFEDE6D8, 0xFFE5DDCC, 0xFFCFC3AC, dp(c, 1f), 0));
        sl.addState(new int[]{},
                new BevelDrawable(r, 0xFFFFFDF8, 0xFFF4EDDF, 0xFFCFC1A7, dp(c, 1f), 18));
        e.setBackground(sl);
        e.setTextColor(C_INK);
        e.setHintTextColor(0xFF958B78);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        e.setMinHeight(dp(c, 46));
        e.setSelectAllOnFocus(false);
        roundOutline(e, 12f);
    }

    static void styleCheck(CheckBox cb, Context c) {
        cb.setTextColor(C_INK);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        cb.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{C_FOREST, 0xFF9C9483}));
        cb.setLineSpacing(dp(c, 2), 1f);
        cb.setPadding(dp(c, 2), dp(c, 4), dp(c, 2), dp(c, 4));
    }

    static void styleStatus(TextView tv, Context c) {
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setLineSpacing(dp(c, 3), 1.05f);
        tv.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        tv.setBackground(new BevelDrawable(dp(c, 12),
                0xFFFFFBF2, 0xFFF4EBD9, 0xFFE0D1B5, dp(c, 1f), 16));
    }

    static void stylePreview(TextView tv, Context c) {
        tv.setBackground(new ConsoleDrawable(c));
        tv.setTextColor(0xFFDCE9DE);
        tv.setHintTextColor(0xFF7C9085);
        tv.setHint("ستظهر المعاينة هنا بعد التشغيل");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setLineSpacing(dp(c, 4), 1.12f);
        tv.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        tv.setMinHeight(dp(c, 360));
        tv.setGravity(Gravity.TOP | Gravity.START);
        tv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setHorizontallyScrolling(false);
        roundOutline(tv, 16f);
    }

    static void styleCaption(TextView tv) {
        tv.setTextColor(C_FOREST);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setLineSpacing(dp(tv.getContext(), 2), 1f);
    }

    static void styleSpinner(Spinner s, Context c) {
        Drawable bg = new BevelDrawable(dp(c, 12),
                0xFFFFFDF8, 0xFFF2EBDD, 0xFFCDBF9F, dp(c, 1.1f), 18);
        Drawable chevron = iconSized(c, ICON_CHEVRON, 0xFF5E6C63, 16f);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, chevron});
        ld.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
        ld.setLayerInsetRelative(1, 0, 0, 14, 0);
        s.setBackground(ld);
        s.setPaddingRelative(dp(c, 12), dp(c, 8), dp(c, 40), dp(c, 8));
        s.setMinimumHeight(dp(c, 46));
        s.setPopupBackgroundDrawable(new BevelDrawable(dp(c, 14),
                0xFFFFFDF8, 0xFFF3ECDD, 0xFFC6B594, dp(c, 1.2f), 20));
        s.setDropDownVerticalOffset(dp(c, 2));
        roundOutline(s, 12f);
    }

    static ArrayAdapter<String> spinnerAdapter(final Context c, String[] items) {
        ArrayAdapter<String> ad = new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(C_INK);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tv.setPadding(0, 0, 0, 0);
                tv.setIncludeFontPadding(false);
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(C_INK);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tv.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
                return tv;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return ad;
    }

    // ============================================================
    //  Tree emblem (canvas drawn)
    // ============================================================
    static final class EmblemView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        EmblemView(Context c) {
            super(c);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private void blob(Canvas cv, float cx, float cy, float r, int light, int dark, float u) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.45f,
                    light, dark, Shader.TileMode.CLAMP));
            p.setAlpha(255);
            cv.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float u = Math.min(w, h) / 64f;
            canvas.save();
            canvas.translate((w - 64f * u) / 2f, (h - 64f * u) / 2f);
            canvas.scale(u, u);

            // ground contact shadow
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0x7A000000);
            p.setShadowLayer(3.5f, 0f, 1.2f, 0x99000000);
            canvas.drawOval(15f, 52.5f, 49f, 60.5f, p);
            p.clearShadowLayer();

            // trunk
            Path trunk = new Path();
            trunk.moveTo(28.4f, 56.4f);
            trunk.quadTo(29.6f, 48f, 29.3f, 43.4f);
            trunk.lineTo(25.6f, 37.2f);
            trunk.lineTo(28.9f, 39.4f);
            trunk.lineTo(31.6f, 44.2f);
            trunk.lineTo(34.2f, 37.8f);
            trunk.lineTo(36.6f, 39.6f);
            trunk.lineTo(33.8f, 44.8f);
            trunk.quadTo(34.3f, 50f, 35.6f, 56.4f);
            trunk.close();
            p.setShader(new LinearGradient(27f, 37f, 37f, 57f,
                    0xFF8A5C33, 0xFF4A2D16, Shader.TileMode.CLAMP));
            canvas.drawPath(trunk, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.8f);
            p.setColor(0x55281408);
            canvas.drawLine(31.8f, 45f, 31.4f, 55.4f, p);
            canvas.drawLine(33.4f, 46f, 33.8f, 55f, p);
            p.setStyle(Paint.Style.FILL);

            // canopy: dark base -> mid greens -> sunlit highlights
            blob(canvas, 23.5f, 30f, 11.5f, 0xFF1A442E, 0xFF0C2216, u);
            blob(canvas, 40.5f, 30f, 11.5f, 0xFF1A442E, 0xFF0C2216, u);
            blob(canvas, 32f, 21.5f, 12.5f, 0xFF1A442E, 0xFF0C2216, u);
            blob(canvas, 32f, 34.5f, 11.5f, 0xFF1A442E, 0xFF0C2216, u);
            blob(canvas, 19.5f, 37.5f, 8f, 0xFF1A442E, 0xFF0C2216, u);
            blob(canvas, 44.5f, 37.5f, 8f, 0xFF1A442E, 0xFF0C2216, u);

            blob(canvas, 25f, 27f, 9.2f, 0xFF3C8258, 0xFF1C4A31, u);
            blob(canvas, 38.5f, 27f, 9.2f, 0xFF3C8258, 0xFF1C4A31, u);
            blob(canvas, 31.5f, 20f, 10f, 0xFF418C5F, 0xFF1E4F35, u);
            blob(canvas, 32f, 31f, 8.2f, 0xFF357850, 0xFF1A462E, u);

            blob(canvas, 27.5f, 22.5f, 6.2f, 0xFF7CC08A, 0xFF3B8158, u);
            blob(canvas, 34.5f, 18.2f, 5.6f, 0xFF86CA93, 0xFF3F865C, u);
            blob(canvas, 22.4f, 27.4f, 4.6f, 0xFF74B782, 0xFF377A52, u);

            // specular dabs
            p.setShader(null);
            p.setColor(0x33FFFFFF);
            canvas.drawCircle(26.4f, 19.6f, 2.3f, p);
            canvas.drawCircle(33.4f, 16.2f, 1.8f, p);
            canvas.drawCircle(21.6f, 25.4f, 1.5f, p);

            // amber fruit accents
            float[][] fruit = {{22.6f, 33.2f, 1.9f}, {41.2f, 24.6f, 1.8f}, {33.2f, 31.8f, 1.7f}};
            for (float[] f : fruit) {
                p.setShader(new RadialGradient(f[0] - 0.6f, f[1] - 0.7f, f[2] * 2f,
                        0xFFFFE4A3, 0xFFB8762B, Shader.TileMode.CLAMP));
                canvas.drawCircle(f[0], f[1], f[2], p);
            }
            p.setShader(null);
            canvas.restore();
        }
    }
}
