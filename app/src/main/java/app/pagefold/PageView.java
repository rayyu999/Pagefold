package app.pagefold;

import android.animation.*;
import android.content.Context;
import android.view.animation.DecelerateInterpolator;
import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.*;

/** Keeps one bounded text layout. All public positions refer to the original book. */
final class PageView extends View {
    interface Listener {
        void pageChanged(int anchor, int start, int end);
        void toggleTools();
        void boundary(boolean atEnd);
    }

    private final Book book;
    private final Listener listener;
    private final int[] blocks;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final ArrayList<Integer> lines = new ArrayList<>();
    private StaticLayout layout;
    private int block = -1, page, anchor, layoutEnd;
    private float spacing;
    private float downX, downY;
    private final float slop;
    private Palette colors = Palette.ALL[0];
    private Face preview;
    private boolean forwardDrag;
    private float fraction;
    private ValueAnimator settling;
    private final Paint paperPaint = new Paint();
    private boolean ignoreGesture;
    private final boolean cjkBook;

    void setPaper(Palette palette) { colors = palette; invalidate(); }

    PageView(Context context, Book book, int initial, Listener listener) {
        super(context);
        this.book = book;
        this.listener = listener;
        anchor = Math.max(0, Math.min(book.length - 1, initial));
        blocks = book.blocks();
        cjkBook = hasCjk(book.text);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> listener.toggleTools());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    private static boolean hasCjk(String text) {
        int limit = Math.min(text.length(), 4000);
        for (int i = 0; i < limit; i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) return true;
        }
        return false;
    }

    static boolean shouldIndentParagraph(CharSequence text, int start, int end) {
        if (start >= end) return false;
        char c = text.charAt(start);
        if (c == ' ' || c == '\t' || c == '\u3000') return false;
        if ("•·▪※★-—–*+".indexOf(c) >= 0) return false;
        return !BookImporter.isHeadingLine(text.subSequence(start, end).toString());
    }

    private static final class ParagraphGapSpan implements LineHeightSpan {
        private final int paraEnd;
        private final int extraPx;

        ParagraphGapSpan(int paraEnd, int extraPx) {
            this.paraEnd = paraEnd;
            this.extraPx = extraPx;
        }

        @Override
        public void chooseHeight(CharSequence text, int start, int end, int spanstartv, int lineHeight,
                                 Paint.FontMetricsInt fm) {
            if (end >= paraEnd) {
                fm.descent += extraPx;
                fm.bottom += extraPx;
            }
        }
    }

    void format(int color, float sizePx, float lineSpacing, Typeface typeface) {
        paint.setColor(color);
        paint.setTypeface(typeface);
        paint.setTextSize(sizePx);
        spacing = lineSpacing;
        layout = null;
        jump(anchor);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        layout = null;
        jump(anchor);
    }

    void jump(int position) {
        if (settling != null) {
            settling.removeAllListeners();
            settling.cancel();
            settling = null;
        }
        preview = null;
        anchor = Math.max(0, Math.min(book.length - 1, position));
        if (getWidth() <= 0 || getHeight() <= 0) return;
        int index = Arrays.binarySearch(blocks, anchor);
        if (index < 0) index = -index - 2;
        if (index != block || layout == null) paginate(index);
        int line = layout.getLineForOffset(Math.min(anchor - blocks[block], layoutEnd));
        int match = Collections.binarySearch(lines, line);
        page = match < 0 ? -match - 2 : match;
        update();
    }

    private void paginate(int index) {
        block = index;
        int start = blocks[block], end = blocks[block + 1];
        while (end > start + 1 && book.text.charAt(end - 1) == '\n') end--;
        layoutEnd = end - start;
        SpannableStringBuilder body = new SpannableStringBuilder(book.text, start, end);
        Book.Chapter chapter = book.chapters.get(book.chapterAt(start));
        boolean hasChapterTitle = chapter.start == start && book.text.startsWith(chapter.title, start);
        if (hasChapterTitle) {
            int stop = Math.min(chapter.title.length(), body.length());
            if (stop > 0) {
                body.setSpan(new RelativeSizeSpan(1.22f), 0, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                body.setSpan(new StyleSpan(Typeface.BOLD), 0, stop, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        applyParagraphTypography(body, start, hasChapterTitle);
        layout = StaticLayout.Builder.obtain(body, 0, body.length(), paint, getWidth())
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setLineSpacing(0, spacing)
                .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                .build();
        lines.clear();
        int line = 0;
        while (line < layout.getLineCount()) {
            lines.add(line);
            int top = layout.getLineTop(line);
            line++;
            while (line < layout.getLineCount() && layout.getLineBottom(line) - top <= getHeight()) line++;
            while (line < layout.getLineCount() && layout.getLineStart(line) < body.length()
                    && body.charAt(layout.getLineStart(line)) == '\n') line++;
        }
    }

    private void applyParagraphTypography(SpannableStringBuilder body, int blockStart, boolean hasChapterTitle) {
        int len = body.length();
        float textSize = paint.getTextSize();
        float mult = Math.max(1f, spacing);
        int indentPx = cjkBook ? Math.round(paint.measureText("汉字")) : 0;
        int bodyGapPx = Math.max(1, Math.round((textSize * (cjkBook ? 0.58f : 0.65f)) / mult));
        int titleGapPx = Math.max(1, Math.round((textSize * 0.85f) / mult));
        int pos = 0;
        while (pos < len) {
            int nl = pos;
            while (nl < len && body.charAt(nl) != '\n') nl++;
            int spanEnd = nl < len ? nl + 1 : len;
            int firstNonWs = pos;
            while (firstNonWs < nl && Character.isWhitespace(body.charAt(firstNonWs))) firstNonWs++;
            if (firstNonWs < nl) {
                boolean isTitle = hasChapterTitle && pos == 0;
                boolean isTrueStart = pos > 0 || blockStart == 0 || book.text.charAt(blockStart - 1) == '\n';
                boolean nextIsBlank = nl < len && (nl + 1 >= len || body.charAt(nl + 1) == '\n');
                if (indentPx > 0 && isTrueStart && !isTitle && shouldIndentParagraph(body, pos, nl)) {
                    body.setSpan(new LeadingMarginSpan.Standard(indentPx, 0), pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (nl < len && !nextIsBlank) {
                    body.setSpan(new ParagraphGapSpan(spanEnd, isTitle ? titleGapPx : bodyGapPx),
                            pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            pos = spanEnd;
        }
    }

    private int pageStart() { return blocks[block] + layout.getLineStart(lines.get(page)); }
    private int pageEnd() {
        return page + 1 < lines.size() ? blocks[block] + layout.getLineStart(lines.get(page + 1))
                : blocks[block + 1];
    }

    private void update() {
        int start = pageStart(), end = pageEnd();
        setContentDescription(book.text.substring(start, end).trim());
        listener.pageChanged(anchor, start, end);
        invalidate();
    }

    private static final class Face {
        final StaticLayout text;
        final int top, bottom, offset;

        Face(StaticLayout text, int top, int bottom, int offset) {
            this.text = text;
            this.top = top;
            this.bottom = bottom;
            this.offset = offset;
        }

        void draw(Canvas canvas) {
            canvas.save();
            canvas.clipRect(0, 0, text.getWidth(), bottom - top);
            canvas.translate(0, -top);
            text.draw(canvas);
            canvas.restore();
        }
    }

    private Face face() {
        int top = layout.getLineTop(lines.get(page));
        int bottom = page + 1 < lines.size() ? layout.getLineTop(lines.get(page + 1)) : layout.getHeight();
        return new Face(layout, top, bottom, pageStart());
    }

    // Previewing the adjacent page must not persist a turn that the reader can still cancel.
    private boolean prepare(boolean forward) {
        if (layout == null || settling != null) return false;
        if ((forward && pageEnd() == book.length) || (!forward && pageStart() == 0)) return false;
        int oldPage = page, oldBlock = block, oldEnd = layoutEnd;
        StaticLayout oldLayout = layout;
        ArrayList<Integer> oldLines = null;
        int candidate = page + (forward ? 1 : -1);
        if (candidate < 0 || candidate >= lines.size()) {
            oldLines = new ArrayList<>(lines);
            paginate(block + (forward ? 1 : -1));
            candidate = forward ? 0 : lines.size() - 1;
        }
        page = candidate;
        preview = face();
        forwardDrag = forward;
        fraction = 0;
        page = oldPage;
        if (oldLines != null) {
            lines.clear();
            lines.addAll(oldLines);
            block = oldBlock;
            layoutEnd = oldEnd;
            layout = oldLayout;
        }
        return true;
    }

    private void settle(boolean commit) {
        if (preview == null) return;
        int destination = preview.offset;
        float to = commit ? 1 : 0;
        settling = ValueAnimator.ofFloat(fraction, to);
        settling.setDuration(Math.max(130, Math.round(280 * Math.abs(to - fraction))));
        settling.setInterpolator(new DecelerateInterpolator());
        settling.addUpdateListener(a -> { fraction = (float) a.getAnimatedValue(); invalidate(); });
        settling.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                settling = null;
                preview = null;
                if (commit) jump(destination);
                else invalidate();
            }
        });
        settling.start();
    }

    void turn(boolean forward) {
        if (layout == null || settling != null) return;
        if (prepare(forward)) settle(true);
        else listener.boundary(forward);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (layout == null) return;
        Face current = face();
        if (preview == null) {
            current.draw(canvas);
            return;
        }
        float fold = getWidth() * (forwardDrag ? 1 - fraction : fraction);
        canvas.save();
        canvas.clipRect(0, 0, fold, getHeight());
        (forwardDrag ? current : preview).draw(canvas);
        canvas.restore();
        canvas.save();
        canvas.clipRect(fold, 0, getWidth(), getHeight());
        (forwardDrag ? preview : current).draw(canvas);
        canvas.restore();
        float width = Math.min(fold, getWidth() - fold);
        if (width < 1) return;
        int shadow = Ui.dp(getContext(), 9);
        paperPaint.setShader(new LinearGradient(fold, 0, fold + width + shadow, 0,
                new int[]{colors.behind, colors.flap, colors.flap, 0x31000000, 0x00000000},
                new float[]{0, .15f, .96f, .97f, 1}, Shader.TileMode.CLAMP));
        canvas.drawRect(fold, 0, fold + width + shadow, getHeight(), paperPaint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX(), y = event.getY();
        float dx = x - downX, dy = y - downY;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                ignoreGesture = settling != null;
                downX = x;
                downY = y;
                break;
            case MotionEvent.ACTION_MOVE:
                if (ignoreGesture) break;
                if (preview == null && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) prepare(dx < 0);
                if (preview != null) {
                    fraction = Math.max(0, Math.min(1, (forwardDrag ? -dx : dx) / getWidth()));
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                if (!ignoreGesture) settle(false);
                break;
            case MotionEvent.ACTION_UP:
                if (ignoreGesture) break;
                if (preview != null) settle(fraction >= .30f);
                else if (Math.abs(dx) >= .30f * getWidth() && Math.abs(dx) > Math.abs(dy)) turn(dx < 0);
                else if (Math.abs(dx) < slop && Math.abs(dy) < slop) {
                    if (x < getWidth() * 0.30f) turn(false);
                    else if (x > getWidth() * 0.70f) turn(true);
                    else performClick();
                }
                break;
        }
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setScrollable(true);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            turn(action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
