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
import java.util.regex.Pattern;

/** Keeps one bounded text layout. All public positions refer to the original book. */
final class PageView extends View {
    interface Listener {
        void pageChanged(int anchor, int start, int end);
        void toggleTools();
        void boundary(boolean atEnd);
        Bitmap loadImage(Book.Image image, int reqWidth, int reqHeight);
        void openImage(Book.Image image);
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
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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

    private static final Pattern CAPTION_PREFIX = Pattern.compile(
            "(?i)^(?:图|表|附图|附表|注|注释|来源|资料来源|figure|fig\\.|table|source|note)[ \\t　:：\\-—.]*[0-9一二三四五六七八九十]");

    static boolean shouldIndentParagraph(CharSequence text, int start, int end) {
        if (start >= end) return false;
        char c = text.charAt(start);
        if (c == Book.IMAGE_MARK || c == ' ' || c == '\t' || c == '\u3000') return false;
        if ("•·▪※★-—–*+".indexOf(c) >= 0) return false;
        return !BookImporter.isHeadingLine(text.subSequence(start, end).toString());
    }

    static boolean isCaptionLine(CharSequence text, int start, int end, boolean afterImage) {
        if (start >= end) return false;
        String s = text.subSequence(start, end).toString().trim();
        if (s.isEmpty() || s.length() > 60) return false;
        if (CAPTION_PREFIX.matcher(s).find()) return true;
        return afterImage && s.length() <= 40 && s.indexOf('。') < 0 && s.indexOf('；') < 0;
    }

    private static boolean hasSentencePunct(CharSequence text, int start, int end) {
        for (int i = start; i < end; i++) {
            if ("。！？.!?;；".indexOf(text.charAt(i)) >= 0) return true;
        }
        return false;
    }

    private static boolean endsLikeProse(CharSequence text, int start, int end) {
        int i = end - 1;
        while (i >= start && Character.isWhitespace(text.charAt(i))) i--;
        if (i < start) return true;
        return "。！？….”’」』.)]".indexOf(text.charAt(i)) >= 0;
    }

    static boolean looksLikeSubheading(CharSequence body, int start, int end,
                                       int prevStart, int prevEnd, boolean prevIsTitle, boolean prevIsImage,
                                       int nextStart, int nextEnd) {
        if (start >= end) return false;
        char first = body.charAt(start);
        if (first == Book.IMAGE_MARK || first == ' ' || first == '\t' || first == '\u3000') return false;
        if ("•·▪※★-—–*+“‘「『\"'(（【[".indexOf(first) >= 0) return false;
        String line = body.subSequence(start, end).toString().trim();
        int len = line.length();
        if (len < 2 || len > 28) return false;
        if (CAPTION_PREFIX.matcher(line).find()) return false;
        char last = line.charAt(len - 1);
        if ("。；！，,、:：-—–….".indexOf(last) >= 0) return false;
        boolean hasLetter = false;
        for (int i = 0; i < len; i++) {
            char c = line.charAt(i);
            if ("。；！“”‘’「」『』\r\n".indexOf(c) >= 0) return false;
            if (Character.isLetter(c)) hasLetter = true;
        }
        if (!hasLetter) return false;
        if (line.contains("说：") || line.contains("道：") || line.contains("问：")) return false;
        if (nextEnd <= nextStart) return false;
        int nextLen = nextEnd - nextStart;
        boolean nextIsProse = nextLen >= 30 || (nextLen > len && hasSentencePunct(body, nextStart, nextEnd));
        if (!nextIsProse) return false;
        if (prevEnd > prevStart && !prevIsTitle && !prevIsImage && !endsLikeProse(body, prevStart, prevEnd)) {
            return false;
        }
        return true;
    }

    private static final class SubheadingGapSpan implements LineHeightSpan {
        private final int paraStart, paraEnd, topExtraPx, bottomExtraPx;

        SubheadingGapSpan(int paraStart, int paraEnd, int topExtraPx, int bottomExtraPx) {
            this.paraStart = paraStart;
            this.paraEnd = paraEnd;
            this.topExtraPx = topExtraPx;
            this.bottomExtraPx = bottomExtraPx;
        }

        @Override
        public void chooseHeight(CharSequence text, int start, int end, int spanstartv, int lineHeight,
                                 Paint.FontMetricsInt fm) {
            if (topExtraPx > 0 && start == paraStart) {
                fm.ascent -= topExtraPx;
                fm.top -= topExtraPx;
            }
            if (bottomExtraPx > 0 && end >= paraEnd) {
                fm.descent += bottomExtraPx;
                fm.bottom += bottomExtraPx;
            }
        }
    }

    private final class InlineImageSpan extends ReplacementSpan {
        private final Book.Image image;
        private final int pageWidth, drawW, drawH, padV;

        InlineImageSpan(Book.Image image, int pageWidth, int drawW, int drawH, int padV) {
            this.image = image;
            this.pageWidth = pageWidth;
            this.drawW = drawW;
            this.drawH = drawH;
            this.padV = padV;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                int targetH = drawH + padV * 2;
                boolean multiplied = end < text.length();
                int rawH = multiplied ? Math.max(1, Math.round(targetH / Math.max(1f, spacing))) : targetH;
                fm.ascent = -rawH;
                fm.top = -rawH;
                fm.descent = 0;
                fm.bottom = 0;
            }
            return pageWidth;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                         int top, int y, int bottom, Paint paint) {
            float left = x + (pageWidth - drawW) * 0.5f;
            float imgTop = top + Math.max(0f, (bottom - top - drawH) * 0.5f);
            RectF dst = new RectF(left, imgTop, left + drawW, imgTop + drawH);
            float radius = Ui.dp(getContext(), 6);
            if (colors.dark) {
                framePaint.setStyle(Paint.Style.FILL);
                framePaint.setColor(0xFFF6F2E8);
                canvas.drawRoundRect(dst, radius, radius, framePaint);
            }
            Bitmap bmp = listener.loadImage(image, drawW, drawH);
            if (bmp != null) {
                canvas.save();
                Path clip = new Path();
                clip.addRoundRect(dst, radius, radius, Path.Direction.CW);
                canvas.clipPath(clip);
                canvas.drawBitmap(bmp, null, dst, imagePaint);
                canvas.restore();
            } else {
                framePaint.setStyle(Paint.Style.FILL);
                framePaint.setColor(colors.bar);
                canvas.drawRoundRect(dst, radius, radius, framePaint);
            }
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 0.75f));
            framePaint.setColor(colors.line);
            canvas.drawRoundRect(dst, radius, radius, framePaint);
        }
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
        applyInlineImages(body, start, end);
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
        int subTopPx = Math.max(1, Math.round(textSize * 0.42f));
        int subBottomWithTopPx = Math.max(0, Math.round((textSize * 0.45f - subTopPx * (mult - 1f)) / mult));
        int subBottomPlainPx = Math.max(1, Math.round((textSize * 0.45f) / mult));
        boolean allowHeuristicSub = book.subheadings.length == 0;
        int pos = 0;
        int prevStart = 0, prevEnd = 0;
        boolean prevWasTitle = false, prevWasImage = false, prevWasBlank = false;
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
                boolean isImageLine = body.charAt(firstNonWs) == Book.IMAGE_MARK;
                int nextStart = spanEnd, nextEnd = spanEnd;
                while (nextStart < len && body.charAt(nextStart) == '\n') nextStart++;
                if (nextStart < len) {
                    nextEnd = nextStart;
                    while (nextEnd < len && body.charAt(nextEnd) != '\n') nextEnd++;
                }
                boolean isCaption = !isTitle && !isImageLine && isTrueStart
                        && isCaptionLine(body, pos, nl, prevWasImage);
                boolean isSubheading = !isTitle && !isImageLine && !isCaption && isTrueStart && (
                        book.isSubheadingAt(blockStart + pos)
                        || BookImporter.isHeadingLine(body.subSequence(pos, nl).toString())
                        || (allowHeuristicSub && looksLikeSubheading(body, pos, nl,
                                prevWasBlank ? 0 : prevStart, prevWasBlank ? 0 : prevEnd,
                                prevWasTitle, prevWasImage, nextStart, nextEnd)));
                if (isSubheading) {
                    body.setSpan(new RelativeSizeSpan(1.08f), pos, nl, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    body.setSpan(new StyleSpan(Typeface.BOLD), pos, nl, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    int topGap = (pos > 0 && !prevWasBlank && !prevWasTitle) ? subTopPx : 0;
                    int botGap = (nl < len && !nextIsBlank) ? (topGap > 0 ? subBottomWithTopPx : subBottomPlainPx) : 0;
                    if (topGap > 0 || botGap > 0) {
                        body.setSpan(new SubheadingGapSpan(pos, spanEnd, topGap, botGap),
                                pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                } else if (isCaption) {
                    body.setSpan(new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                            pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    body.setSpan(new RelativeSizeSpan(0.88f), pos, nl, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    body.setSpan(new ForegroundColorSpan(colors.muted), pos, nl, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (nl < len && !nextIsBlank) {
                        body.setSpan(new ParagraphGapSpan(spanEnd, bodyGapPx),
                                pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                } else {
                    if (indentPx > 0 && isTrueStart && !isTitle && !isImageLine && shouldIndentParagraph(body, pos, nl)) {
                        body.setSpan(new LeadingMarginSpan.Standard(indentPx, 0), pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    if (nl < len && !nextIsBlank && !isImageLine) {
                        body.setSpan(new ParagraphGapSpan(spanEnd, isTitle ? titleGapPx : bodyGapPx),
                                pos, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
                prevStart = pos;
                prevEnd = nl;
                prevWasTitle = isTitle;
                prevWasImage = isImageLine;
                prevWasBlank = false;
            } else {
                prevWasBlank = true;
            }
            pos = spanEnd;
        }
    }

    private void applyInlineImages(SpannableStringBuilder body, int blockStart, int blockEnd) {
        if (book.images.isEmpty()) return;
        int maxW = Math.max(1, getWidth());
        int maxH = Math.max(1, Math.round(getHeight() * 0.62f));
        float density = getResources().getDisplayMetrics().density;
        int padV = Ui.dp(getContext(), 8);
        for (Book.Image img : book.images) {
            if (img.offset < blockStart || img.offset >= blockEnd) continue;
            int rel = img.offset - blockStart;
            if (rel < 0 || rel >= body.length() || body.charAt(rel) != Book.IMAGE_MARK) continue;
            float desiredW = Math.min(maxW, Math.max(img.width, img.width * Math.min(2f, density * 0.75f)));
            float scale = Math.min(desiredW / img.width, (float) maxH / img.height);
            int drawW = Math.max(1, Math.round(img.width * scale));
            int drawH = Math.max(1, Math.round(img.height * scale));
            body.setSpan(new InlineImageSpan(img, maxW, drawW, drawH, padV),
                    rel, rel + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private Book.Image hitImage(float touchX, float touchY) {
        if (layout == null || book.images.isEmpty()) return null;
        int pStart = pageStart(), pEnd = pageEnd();
        int top = layout.getLineTop(lines.get(page));
        int blockStart = blocks[block];
        for (Book.Image img : book.images) {
            if (img.offset < pStart || img.offset >= pEnd) continue;
            int rel = img.offset - blockStart;
            if (rel < 0 || rel >= layoutEnd) continue;
            int line = layout.getLineForOffset(rel);
            float lineTop = layout.getLineTop(line) - top;
            float lineBottom = layout.getLineBottom(line) - top;
            if (touchY >= lineTop && touchY <= lineBottom) return img;
        }
        return null;
    }

    private int pageStart() { return blocks[block] + layout.getLineStart(lines.get(page)); }
    private int pageEnd() {
        return page + 1 < lines.size() ? blocks[block] + layout.getLineStart(lines.get(page + 1))
                : blocks[block + 1];
    }

    private void update() {
        int start = pageStart(), end = pageEnd();
        setContentDescription(book.text.substring(start, end).replace(String.valueOf(Book.IMAGE_MARK), "插图").trim());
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
                    Book.Image tapped = hitImage(x, y);
                    if (tapped != null) listener.openImage(tapped);
                    else if (x < getWidth() * 0.30f) turn(false);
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
