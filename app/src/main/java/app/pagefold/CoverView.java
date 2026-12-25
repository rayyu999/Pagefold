package app.pagefold;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.view.View;

/** The six cover illustrations use the 120 x 170 artboard from the design. */
final class CoverView extends View {
    private static final int[] BASE = {0xFF1D3A4A, 0xFFF1E9D8, 0xFFD8B26A, 0xFFEEE8DB, 0xFF4C6848, 0xFF1B1A1F};
    private static final RectF DEST = new RectF(0, 0, 120, 170);
    private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Book book;
    private final int variant;
    private final boolean folded;
    private final Bitmap cover;
    private final Rect src;

    CoverView(Context c, Book book, boolean folded, Bitmap cover) {
        super(c);
        this.book = book;
        this.folded = folded;
        this.cover = cover;
        variant = book.isSample() ? Integer.parseInt(book.id.substring(7)) - 1
                : Math.floorMod(book.id.hashCode(), BASE.length);
        if (cover != null && cover.getWidth() > 0 && cover.getHeight() > 0) {
            int cw = cover.getWidth(), ch = cover.getHeight();
            float targetRatio = 120f / 170f;
            if ((float) cw / ch > targetRatio) {
                int cropW = Math.max(1, Math.round(ch * targetRatio));
                int left = (cw - cropW) / 2;
                src = new Rect(left, 0, left + cropW, ch);
            } else {
                int cropH = Math.max(1, Math.round(cw / targetRatio));
                int top = (ch - cropH) / 2;
                src = new Rect(0, top, cw, top + cropH);
            }
        } else {
            src = null;
        }
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, Math.round(width * 170f / 120));
    }

    private void circle(Canvas c, int color, float x, float y, float radius) {
        p.setColor(color);
        c.drawCircle(x, y, radius, p);
    }

    private void triangle(Canvas c, int color, float x, float y, float a, float b, float u, float v) {
        p.setColor(color);
        Path shape = new Path();
        shape.moveTo(x, y);
        shape.lineTo(a, b);
        shape.lineTo(u, v);
        shape.close();
        c.drawPath(shape, p);
    }

    private void wave(Canvas c, int color, int y, float amplitude, boolean solid) {
        Path wave = new Path();
        wave.moveTo(0, y);
        int n = solid ? 4 : 2;
        for (int i = 0; i < n; i++) {
            wave.quadTo((i + .5f) * 120 / n, y + (i % 2 == 0 ? -amplitude : amplitude), (i + 1) * 120 / n, y);
        }
        if (solid) {
            wave.lineTo(120, 170);
            wave.lineTo(0, 170);
            wave.close();
        }
        p.setColor(color);
        p.setStrokeWidth(1.6f);
        p.setStyle(solid ? Paint.Style.FILL : Paint.Style.STROKE);
        c.drawPath(wave, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        c.scale(getWidth() / 120f, getHeight() / 170f);
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, 120, 170), new float[]{3,3,7,7,7,7,3,3}, Path.Direction.CW);
        c.clipPath(clip);
        if (cover != null && !cover.isRecycled() && src != null) {
            c.drawBitmap(cover, src, DEST, imagePaint);
            p.setShader(new LinearGradient(0,0,18,0, new int[]{0x38000000,0,0x22FFFFFF,0},
                    new float[]{0,.45f,.6f,1}, Shader.TileMode.CLAMP));
            c.drawRect(0,0,18,170,p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f);
            p.setColor(0x1F000000);
            c.drawPath(clip, p);
            p.setStyle(Paint.Style.FILL);
        } else {
            c.drawColor(BASE[variant]);
            switch (variant) {
                case 0:
                    circle(c, Ui.PAPER, 90, 64, 13);
                    wave(c, 0xFF2C5669, 106, 10, true);
                    wave(c, 0xFF3D7187, 126, 10, true);
                    wave(c, 0xFF5C91A6, 148, 10, true);
                    break;
                case 1:
                    triangle(c, Ui.ACCENT, 60,64,20,130,60,114);
                    triangle(c, 0xFFA9371F, 60,64,100,130,60,114);
                    triangle(c, Ui.INK, 60,114,100,130,60,144);
                    circle(c, Ui.INK, 24,68,1.6f);
                    circle(c, Ui.INK, 96,78,1.2f);
                    circle(c, Ui.INK, 84,58,1);
                    circle(c, Ui.INK, 36,94,1);
                    break;
                case 2:
                    for (int i = 0; i < 3; i++) wave(c, Ui.PAPER, 80 + 18 * i, 15 - 2 * i, false);
                    wave(c, 0xFF33291F, 135, 16, true);
                    break;
                case 3:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.2f);
                    p.setColor(0xFFB9AA8B);
                    for (int i = 0; i < 4; i++) c.drawOval(16 + i*12,76 + i*9,108 - i*12,144 - i*9,p);
                    p.setStyle(Paint.Style.FILL);
                    circle(c, Ui.ACCENT, 62, 110, 3.4f);
                    break;
                case 4:
                    circle(c, 0xFF6C8A60, 26,150,34);
                    circle(c, 0xFF8DAE79, 74,158,38);
                    circle(c, 0xFFB4CD9A, 108,136,22);
                    circle(c, 0xFFB4CD9A, 48,170,20);
                    break;
                case 5:
                    circle(c, 0x29F2C14E,102,104,17);
                    for (int i = 0; i < 7; i++) {
                        float x = 10.5f + i * 14.5f;
                        p.setColor(i == 6 ? 0xFFF2C14E : 0xFF4B4852);
                        c.drawRoundRect(x,96,x+9,111,2,2,p);
                    }
                    break;
            }
            p.setShader(new LinearGradient(0,0,18,0, new int[]{0x38000000,0,0x22FFFFFF,0},
                    new float[]{0,.45f,.6f,1}, Shader.TileMode.CLAMP));
            c.drawRect(0,0,18,170,p);
            p.setShader(null);
            p.setColor(variant == 0 || variant >= 4 ? Ui.PAPER : Ui.INK);
            p.setTypeface(Ui.BOLD);
            p.setTextSize(13);
            c.drawText(TextUtils.ellipsize(book.title, p, 98, TextUtils.TruncateAt.END).toString(),12,folded ? 39 : 32,p);
            p.setTextSize(9);
            p.setAlpha(205);
            c.drawText(TextUtils.ellipsize(book.author, p, 92, TextUtils.TruncateAt.END).toString(),12,folded ? 54 : 47,p);
            p.setAlpha(255);
        }
        if (folded) {
            triangle(c, Ui.CREAM, 94,0,120,0,120,26);
            triangle(c, 0xFFFFFBF3, 94,0,94,26,120,26);
        }
        c.restore();
    }
}
