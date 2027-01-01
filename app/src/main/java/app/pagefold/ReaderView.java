package app.pagefold;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

import java.util.ArrayList;

import static app.pagefold.Ui.*;

final class ReaderView extends FrameLayout implements PageView.Listener {
    final Book book;
    private final MainActivity host;
    private final Library library;
    private final ReadingState state;
    private final PageView page;
    private final LinearLayout body, top, bottom;
    private final Corner corner;
    private final TextView head, foot;
    private TextView currentTitle, location, percent, prev, next, foldLabel;
    private ImageView foldIcon;
    private SeekBar seek;
    private Palette colors;
    private boolean tools;
    private int start, end, chapter;
    private FrameLayout modal;

    ReaderView(MainActivity host, Library library, Book book, int position) {
        super(host);
        this.host = host;
        this.library = library;
        this.book = book;
        state = library.state(book.id);
        body = column(host);
        addView(body, new LayoutParams(MATCH, MATCH));
        LinearLayout stage = column(host);
        pad(stage, 28, 56, 28, 76);
        body.addView(stage, fill());
        page = new PageView(host, book, position >= 0 ? position : state.offset, this);
        stage.addView(page, fill());
        foot = text(host, "", 12, 0);
        foot.setGravity(Gravity.CENTER);
        foot.setLetterSpacing(.06f);
        addView(foot, new LayoutParams(MATCH, dp(host, 62), Gravity.BOTTOM));
        head = label(host, "", 12, 0);
        head.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        head.setLetterSpacing(.04f);
        pad(head, 8, 0, 8, 0);
        action(head, 0, 8, () -> drawer(false));
        LayoutParams headParams = new LayoutParams(MATCH, dp(host, 48), Gravity.TOP);
        headParams.topMargin = dp(host, 4);
        headParams.setMarginStart(dp(host, 20));
        headParams.setMarginEnd(dp(host, 62));
        addView(head, headParams);
        corner = new Corner();
        corner.setOnClickListener(v -> toggleFold());
        addView(corner, new LayoutParams(dp(host, 58), dp(host, 58), Gravity.TOP | Gravity.END));
        top = row(host);
        bottom = column(host);
        addView(top, new LayoutParams(MATCH, dp(host, 54), Gravity.TOP));
        addView(bottom, new LayoutParams(MATCH, dp(host, 76), Gravity.BOTTOM));
        applyStyle();
        setAlpha(0);
        setTranslationY(dp(host, 22));
        animate().alpha(1).translationY(0).setDuration(230).start();
    }

    private void applyStyle() {
        colors = Palette.of(library);
        int fontSize = library.prefs.getInt("size", 19);
        int spacing = library.prefs.getInt("spacing", 1);
        int font = library.prefs.getInt("font", 0);
        host.paper(colors.paper, colors.dark);
        setBackgroundColor(colors.paper);
        head.setTextColor(colors.muted);
        foot.setTextColor(colors.muted);
        buildTools();
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSize, getResources().getDisplayMetrics());
        page.setPaper(colors);
        page.format(colors.ink, px, new float[]{1.6f, 1.75f, 1.95f}[spacing],
                font == 0 ? serif(host) : Typeface.SANS_SERIF);
        chrome();
    }

    private void buildTools() {
        top.removeAllViews();
        bottom.removeAllViews();
        top.setBackgroundColor(colors.paper);
        bottom.setBackgroundColor(colors.paper);
        pad(top, 6, 0, 8, 0);
        LinearLayout shelf = row(host);
        shelf.addView(icon(host, R.drawable.g_prev, colors.ink), lp(host, 22, 22));
        shelf.addView(text(host, "书架", 14, colors.ink));
        action(shelf, 0, 12, host::showShelf);
        top.addView(shelf, lp(host, 64, 48));
        currentTitle = label(host, "", 15, colors.ink);
        currentTitle.setTypeface(BOLD);
        pad(currentTitle, 6, 0, 6, 0);
        action(currentTitle, 0, 8, () -> drawer(false));
        top.addView(currentTitle, flex(host, 48));
        top.addView(tool(R.drawable.g_list, "目录", () -> drawer(false)));
        LinearLayout mark = tool(R.drawable.g_fold, "折角", this::toggleFold);
        foldIcon = (ImageView) mark.getChildAt(0);
        foldLabel = (TextView) mark.getChildAt(1);
        top.addView(mark);
        top.addView(tool(R.drawable.g_sliders, "设置", this::settings));
        pad(bottom, 20, 5, 20, 2);
        LinearLayout progress = row(host);
        location = label(host, "", 12, colors.muted);
        percent = text(host, "", 12, colors.muted);
        progress.addView(location, flex(host, 20));
        progress.addView(percent);
        bottom.addView(progress);
        LinearLayout nav = row(host);
        prev = chapterButton("上一章", -1);
        next = chapterButton("下一章", 1);
        nav.addView(prev, lp(host, WRAP, 48));
        seek = new SeekBar(host);
        seek.setMax(book.length - 1);
        seek.setThumbTintList(ColorStateList.valueOf(colors.accent));
        seek.setProgressTintList(ColorStateList.valueOf(colors.accent));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(colors.line));
        seek.setContentDescription("阅读进度");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;
            public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (!fromUser) return;
                if (!dragging) page.jump(value);
                else {
                    location.setText(book.chapters.get(book.chapterAt(value)).title);
                    percent.setText((int) (100L * value / Math.max(1, book.length - 1)) + "%");
                }
            }
            public void onStopTrackingTouch(SeekBar bar) { dragging = false; page.jump(bar.getProgress()); }
        });
        nav.addView(seek, flex(host, 48));
        nav.addView(next, lp(host, WRAP, 48));
        bottom.addView(nav);
    }

    private LinearLayout tool(int image, String name, Runnable run) {
        LinearLayout button = column(host);
        button.setGravity(Gravity.CENTER);
        button.setLayoutParams(lp(host, 48, 48));
        button.addView(icon(host, image, colors.ink), lp(host, 22, 22));
        button.addView(text(host, name, 11, colors.ink), lp(host, WRAP, 17));
        action(button, 0, 12, run);
        return button;
    }

    private TextView chapterButton(String label, int direction) {
        TextView t = text(host, label, 14, colors.accent);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(host, 48));
        action(t, 0, 8, () -> {
            int target = chapter + direction;
            if (target >= 0 && target < book.chapters.size()) page.jump(book.chapters.get(target).start);
        });
        return t;
    }

    @Override public void pageChanged(int anchor, int start, int end) {
        this.start = start;
        this.end = end;
        chapter = book.chapterAt(start);
        state.visit(anchor, end, book.length);
        String label = book.chapters.get(chapter).title;
        library.save(book.id, state, label);
        currentTitle.setText(label);
        head.setText(label);
        head.setContentDescription("当前章节：" + label + "，点按打开目录");
        String marker = state.percent == 100 ? "读完" : state.percent + "%";
        foot.setText(book.chapters.size() > 1
                ? "第 " + (chapter + 1) + " / " + book.chapters.size() + " 章  ·  " + marker
                : marker);
        location.setText("第 " + (chapter + 1) + " / " + book.chapters.size() + " 章");
        percent.setText(marker);
        seek.setProgress(state.percent == 100 ? book.length - 1 : anchor);
        prev.setEnabled(chapter > 0);
        next.setEnabled(chapter + 1 < book.chapters.size());
        prev.setAlpha(prev.isEnabled() ? 1 : .38f);
        next.setAlpha(next.isEnabled() ? 1 : .38f);
        reflectFold();
    }

    private void reflectFold() {
        boolean folded = state.foldIn(start, end) != null;
        corner.setSelected(folded);
        corner.setContentDescription(folded ? "取消折角" : "添加折角");
        corner.invalidate();
        foldLabel.setTextColor(folded ? colors.accent : colors.ink);
        foldIcon.setColorFilter(folded ? colors.accent : colors.ink);
        ((View) foldIcon.getParent()).setContentDescription(corner.getContentDescription());
    }

    private void toggleFold() {
        if (end <= start) return;
        Integer mark = state.foldIn(start, end);
        if (mark == null) state.folds.add(start);
        else state.folds.remove(mark);
        library.save(book.id, state, book.chapters.get(chapter).title);
        reflectFold();
        corner.setPivotX(corner.getWidth());
        corner.setPivotY(0);
        corner.setScaleX(.35f);
        corner.setScaleY(.35f);
        corner.animate().scaleX(1).scaleY(1).setDuration(185).start();
        toast(host, mark == null ? "已折角" : "已取消折角");
    }

    @Override public void boundary(boolean atEnd) { toast(host, atEnd ? "已读完" : "已经是第一页"); }
    @Override public void toggleTools() { tools = !tools; chrome(); }
    @Override public Bitmap loadImage(Book.Image image, int reqWidth, int reqHeight) {
        return library.inlineImage(book.id, image.name, reqWidth, reqHeight);
    }
    @Override public void openImage(Book.Image image) {
        Bitmap bmp = library.fullInlineImage(book.id, image.name);
        if (bmp == null) bmp = library.inlineImage(book.id, image.name, 1600, 1600);
        if (bmp == null) { toast(host, "无法加载插图"); return; }
        FrameLayout viewer = new FrameLayout(host);
        viewer.setBackgroundColor(0xEE11100E);
        ZoomImageView zoom = new ZoomImageView(host, bmp, this::dismiss);
        viewer.addView(zoom, new LayoutParams(MATCH, MATCH));
        ImageView close = button(host, R.drawable.g_close, "关闭插图", 0xFFF4EEE0, this::dismiss);
        LayoutParams closeLp = new LayoutParams(dp(host, 48), dp(host, 48), Gravity.TOP | Gravity.END);
        closeLp.topMargin = dp(host, 12);
        closeLp.setMarginEnd(dp(host, 12));
        viewer.addView(close, closeLp);
        TextView hint = text(host, "双指缩放 · 双击放大 · 轻点关闭", 12, 0xBBF4EEE0);
        hint.setGravity(Gravity.CENTER);
        LayoutParams hintLp = new LayoutParams(MATCH, dp(host, 44), Gravity.BOTTOM);
        hintLp.bottomMargin = dp(host, 12);
        viewer.addView(hint, hintLp);
        dismiss();
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        modal = viewer;
        addView(modal, new LayoutParams(MATCH, MATCH));
    }

    private void chrome() {
        top.setVisibility(tools ? VISIBLE : GONE);
        bottom.setVisibility(tools ? VISIBLE : GONE);
        head.setVisibility(tools ? GONE : VISIBLE);
        corner.setVisibility(tools ? GONE : VISIBLE);
        foot.setVisibility(tools ? GONE : VISIBLE);
    }

    boolean back() {
        if (modal != null) dismiss();
        else if (tools) toggleTools();
        else return false;
        return true;
    }

    private void dismiss() {
        if (modal != null) removeView(modal);
        modal = null;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private void overlay(View panel, LayoutParams params, boolean side) {
        boolean first = modal == null;
        dismiss();
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        modal = new FrameLayout(host);
        modal.setBackgroundColor(0x69000000);
        modal.setOnClickListener(v -> dismiss());
        panel.setClickable(true);
        modal.addView(panel, params);
        addView(modal, new LayoutParams(MATCH, MATCH));
        if (first) {
            if (side) panel.setTranslationX(-params.width);
            else panel.setTranslationY(dp(host, 180));
            panel.animate().translationX(0).translationY(0).setDuration(220).start();
        }
    }

    private void drawer(boolean marks) {
        LinearLayout panel = column(host);
        panel.setBackgroundColor(colors.paper);
        LinearLayout header = row(host);
        pad(header, 20, 14, 10, 8);
        LinearLayout meta = column(host);
        meta.addView(title(host, book.title, 20, colors.ink));
        space(meta, 4);
        String byline = book.author.isEmpty() ? "本地导入" : book.author;
        if (book.chapters.size() > 1) byline += "  ·  共 " + book.chapters.size() + " 章";
        meta.addView(label(host, byline, 12, colors.muted));
        header.addView(meta, flex(host, WRAP));
        header.addView(button(host, R.drawable.g_close, "关闭", colors.ink, this::dismiss));
        panel.addView(header);
        LinearLayout tabs = row(host);
        pad(tabs, 12, 0, 8, 0);
        for (int i = 0; i < 2; i++) {
            boolean showMarks = i == 1;
            boolean selected = marks == showMarks;
            TextView tab = text(host, showMarks ? "折角  " + state.folds.size() : "目录",
                    15, selected ? colors.accent : colors.muted);
            tab.setGravity(Gravity.CENTER);
            tab.setSelected(selected);
            if (selected) tab.setTypeface(Typeface.DEFAULT_BOLD);
            action(tab, 0, 10, () -> drawer(showMarks));
            tabs.addView(tab, lp(host, showMarks ? 98 : 64, 48));
        }
        panel.addView(tabs);
        View rule = new View(host);
        rule.setBackgroundColor(colors.line);
        panel.addView(rule, lp(host, MATCH, 1));
        ArrayList<Integer> offsets = new ArrayList<>(state.folds);
        if (marks && offsets.isEmpty()) {
            TextView empty = text(host, "还没有折角\n轻点页面右上角，折起一角", 14, colors.muted);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(host, 7), 1);
            panel.addView(empty, lp(host, MATCH, 154));
        } else {
            ListView list = new ListView(host);
            list.setDivider(null);
            int[] levels = marks ? null : Book.displayLevels(book.chapters);
            boolean hasHierarchy = false;
            if (levels != null) {
                for (int l : levels) {
                    if (l > 0) { hasHierarchy = true; break; }
                }
            }
            final boolean tiered = hasHierarchy;
            final int subtleRule = (colors.line & 0x00FFFFFF) | 0x4D000000;
            list.setAdapter(new BaseAdapter() {
                public int getCount() { return marks ? offsets.size() : book.chapters.size(); }
                public Integer getItem(int i) { return marks ? offsets.get(i) : book.chapters.get(i).start; }
                public long getItemId(int i) { return getItem(i); }
                public View getView(int i, View recycled, ViewGroup parent) {
                    int offset = getItem(i);
                    boolean active = marks ? offset >= start && offset < end : chapter == i;
                    int lvl = marks ? 0 : levels[i];
                    boolean groupHead = !marks && tiered && lvl == 0
                            && i + 1 < levels.length && levels[i + 1] > 0;
                    boolean nextGroupHead = !marks && tiered && i + 1 < levels.length && levels[i + 1] == 0
                            && i + 2 < levels.length && levels[i + 2] > 0;
                    LinearLayout wrapper = column(host);
                    if (groupHead && i > 0) {
                        View sep = new View(host);
                        sep.setBackgroundColor(colors.line);
                        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(MATCH, 1);
                        sepLp.setMargins(dp(host, 20), dp(host, 6), dp(host, 16), 0);
                        wrapper.addView(sep, sepLp);
                    }
                    LinearLayout line = row(host);
                    View bar = new View(host);
                    bar.setBackgroundColor(active ? colors.accent : 0);
                    line.addView(bar, lp(host, 3, MATCH));
                    LinearLayout text = column(host);
                    int leftPad = marks ? 17 : (lvl == 0 ? 17 : (lvl == 1 ? 33 : 49));
                    if (marks) {
                        pad(text, 17, 14, 10, 14);
                    } else {
                        int topPad = groupHead ? (i > 0 ? 14 : 14) : (lvl >= 2 ? 10 : (lvl == 1 ? 12 : 13));
                        int bottomPad = groupHead ? 10 : (lvl >= 2 ? 10 : (lvl == 1 ? 12 : 13));
                        pad(text, leftPad, topPad, 16, bottomPad);
                    }
                    String labelText = marks ? book.chapters.get(book.chapterAt(offset)).title : book.chapters.get(i).title;
                    int color = active ? colors.accent : (!marks && lvl >= 2 ? colors.muted : colors.ink);
                    TextView item = label(host, labelText, 15, color);
                    if (!marks) {
                        if (lvl >= 2) item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                        else if (tiered && lvl == 1) item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                        if (active || (tiered && lvl == 0)) item.setTypeface(BOLD);
                    } else if (active) {
                        item.setTypeface(BOLD);
                    }
                    text.addView(item);
                    if (marks) {
                        String excerpt = book.text.substring(offset, Math.min(offset + 80, book.length));
                        space(text, 5);
                        text.addView(label(host, excerpt.trim().replace('\n', ' '), 12, colors.muted));
                    }
                    text.setMinimumHeight(dp(host, marks ? 50 : (lvl >= 2 ? 42 : (lvl == 1 ? 46 : 48))));
                    action(text, active ? colors.bar : 0, 0, () -> {
                        dismiss();
                        if (tools) { tools = false; chrome(); }
                        page.jump(offset);
                    });
                    line.addView(text, flex(host, WRAP));
                    if (marks) line.addView(button(host, R.drawable.g_close, "删除折角", colors.muted, () -> {
                        state.folds.remove(offset);
                        library.save(book.id, state, book.chapters.get(chapter).title);
                        reflectFold();
                        drawer(true);
                    }));
                    wrapper.addView(line);
                    if (!marks && !nextGroupHead && i + 1 < levels.length) {
                        View div = new View(host);
                        div.setBackgroundColor(subtleRule);
                        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(MATCH, 1);
                        divLp.setMargins(dp(host, 3 + leftPad), 0, dp(host, 16), 0);
                        wrapper.addView(div, divLp);
                    }
                    return wrapper;
                }
            });
            if (!marks) list.setSelection(Math.max(0, chapter - 2));
            panel.addView(list, fill());
        }
        if (marks && offsets.isEmpty()) panel.addView(new Space(host), fill());
        View footerRule = new View(host);
        footerRule.setBackgroundColor(colors.line);
        panel.addView(footerRule, lp(host, MATCH, 1));
        TextView remove = text(host, "从书架删除", 14, colors.dark ? colors.accent : 0xFFAC381F);
        remove.setTypeface(BOLD);
        remove.setGravity(Gravity.CENTER);
        remove.setContentDescription("从书架删除《" + book.title + "》");
        action(remove, 0, 0, () -> host.confirmDelete(book, true));
        panel.addView(remove, lp(host, MATCH, 52));
        overlay(panel, new LayoutParams(Math.min(dp(host, 318), (int) (getWidth() * .86f)), MATCH, Gravity.START), true);
    }

    private void settings() {
        ScrollView scroll = new ScrollView(host);
        scroll.setBackground(shape(host, colors.paper, 20));
        LinearLayout sheet = column(host);
        pad(sheet, 20, 10, 20, 20);
        scroll.addView(sheet);
        View grab = new View(host);
        grab.setBackground(shape(host, colors.line, 2));
        LinearLayout.LayoutParams grip = lp(host, 36, 4);
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        sheet.addView(grab, grip);
        LinearLayout header = row(host);
        header.addView(title(host, "阅读设置", 17, colors.ink), flex(host, WRAP));
        TextView done = text(host, "完成", 15, colors.accent);
        done.setGravity(Gravity.CENTER);
        action(done, 0, 12, this::dismiss);
        header.addView(done, lp(host, 48, 48));
        sheet.addView(header);

        sheet.addView(new ReadingOptions(host, library, () -> {
            applyStyle();
            settings();
        }));
        overlay(scroll, new LayoutParams(MATCH, WRAP, Gravity.BOTTOM), false);
    }

    private final class Corner extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Corner() { super(ReaderView.this.host); }

        @Override protected void onDraw(Canvas canvas) {
            float n = getWidth();
            if (!isSelected()) return;
            canvas.drawColor(colors.behind);
            Path triangle = new Path();
            triangle.moveTo(0, 0);
            triangle.lineTo(n, n);
            triangle.lineTo(0, n);
            triangle.close();
            paint.setColor(colors.flap);
            canvas.drawPath(triangle, paint);
            paint.setColor(0x22000000);
            paint.setStrokeWidth(dp(host, 2));
            canvas.drawLine(0, 0, n, n, paint);
        }
    }

    private static final class ZoomImageView extends View {
        private final Bitmap bitmap;
        private final Runnable onClose;
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScaleGestureDetector scaler;
        private final GestureDetector gestures;
        private float scale = 1f, panX = 0f, panY = 0f;

        ZoomImageView(MainActivity host, Bitmap bitmap, Runnable onClose) {
            super(host);
            this.bitmap = bitmap;
            this.onClose = onClose;
            cardPaint.setColor(0xFFFAF7F0);
            scaler = new ScaleGestureDetector(host, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    scale = Math.max(1f, Math.min(4f, scale * d.getScaleFactor()));
                    clampPan();
                    invalidate();
                    return true;
                }
            });
            gestures = new GestureDetector(host, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (scale <= 1.05f) onClose.run();
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    scale = scale > 1.5f ? 1f : 2.4f;
                    if (scale == 1f) { panX = 0f; panY = 0f; }
                    clampPan();
                    invalidate();
                    return true;
                }
                @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                    if (scale > 1.02f) {
                        panX -= dx;
                        panY -= dy;
                        clampPan();
                        invalidate();
                        return true;
                    }
                    return false;
                }
            });
        }

        private float baseWidth() {
            int pad = dp(getContext(), 20);
            float availW = Math.max(1, getWidth() - pad * 2);
            float availH = Math.max(1, getHeight() - dp(getContext(), 140));
            float fit = Math.min(availW / bitmap.getWidth(), availH / bitmap.getHeight());
            return bitmap.getWidth() * fit;
        }

        private float baseHeight() {
            int pad = dp(getContext(), 20);
            float availW = Math.max(1, getWidth() - pad * 2);
            float availH = Math.max(1, getHeight() - dp(getContext(), 140));
            float fit = Math.min(availW / bitmap.getWidth(), availH / bitmap.getHeight());
            return bitmap.getHeight() * fit;
        }

        private void clampPan() {
            float maxX = Math.max(0f, (baseWidth() * scale - getWidth()) * 0.5f + dp(getContext(), 24));
            float maxY = Math.max(0f, (baseHeight() * scale - getHeight()) * 0.5f + dp(getContext(), 48));
            if (scale <= 1.01f) { panX = 0f; panY = 0f; return; }
            panX = Math.max(-maxX, Math.min(maxX, panX));
            panY = Math.max(-maxY, Math.min(maxY, panY));
        }

        @Override protected void onDraw(Canvas canvas) {
            if (getWidth() <= 0 || getHeight() <= 0) return;
            float drawW = baseWidth() * scale;
            float drawH = baseHeight() * scale;
            float left = (getWidth() - drawW) * 0.5f + panX;
            float top = (getHeight() - drawH) * 0.5f + panY;
            RectF dst = new RectF(left, top, left + drawW, top + drawH);
            float r = dp(getContext(), 6);
            canvas.drawRoundRect(dst, r, r, cardPaint);
            canvas.drawBitmap(bitmap, null, dst, bmpPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            scaler.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }
    }
}
