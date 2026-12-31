package app.pagefold;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

final class Ui {
    static final int PAPER = 0xFFF4EEE0, INK = 0xFF221F1A, MUTED = 0xFF6B6356;
    static final int ACCENT = 0xFFCF4A2E, LINE = 0xFFDCD3BF, CREAM = 0xFFEBE3D1;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static volatile Typeface bundledSerif;

    static Typeface serif(Context c) {
        Typeface cached = bundledSerif;
        if (cached != null) return cached;
        if (c != null) {
            try {
                cached = Typeface.createFromAsset(c.getAssets(), "fonts/NotoSerifSC-Subset.otf");
                if (cached != null) {
                    bundledSerif = cached;
                    return cached;
                }
            } catch (RuntimeException ignored) { }
        }
        return SERIF;
    }

    static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout.LayoutParams lp(Context c, int w, int h) {
        return new LinearLayout.LayoutParams(w > 0 ? dp(c, w) : w, h > 0 ? dp(c, h) : h);
    }

    static LinearLayout.LayoutParams flex(Context c, int height) {
        LinearLayout.LayoutParams p = lp(c, 0, height);
        p.weight = 1;
        return p;
    }

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(MATCH, 0, 1);
    }

    static void pad(View v, int l, int t, int r, int b) {
        Context c = v.getContext();
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    static LinearLayout column(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    static LinearLayout row(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    static void space(LinearLayout parent, int size) {
        Context c = parent.getContext();
        parent.addView(new Space(c), lp(c, size, size));
    }

    static TextView text(Context c, String label, int size, int color) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static TextView title(Context c, String label, int size, int color) {
        TextView title = text(c, label, size, color);
        title.setTypeface(serif(c), Typeface.BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        return title;
    }

    static TextView label(Context c, String label, int size, int color) {
        TextView t = text(c, label, size, color);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable shape(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    static void action(View view, int background, int radius, Runnable click) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x267A6757),
                shape(view.getContext(), background, radius), shape(view.getContext(), 0xFFFFFFFF, radius)));
        view.setOnClickListener(v -> click.run());
        view.setFocusable(true);
    }

    static ImageView icon(Context c, int resource, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(resource);
        v.setColorFilter(color);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }

    static ImageView button(Context c, int resource, String description, int color, Runnable click) {
        ImageView v = icon(c, resource, color);
        v.setContentDescription(description);
        pad(v, 12, 12, 12, 12);
        v.setLayoutParams(lp(c, 48, 48));
        action(v, 0, 24, click);
        return v;
    }

    static void toast(Context c, String message) {
        Toast.makeText(c, message, Toast.LENGTH_SHORT).show();
    }
}
