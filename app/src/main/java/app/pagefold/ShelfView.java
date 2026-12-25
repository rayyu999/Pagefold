package app.pagefold;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.List;
import static app.pagefold.Ui.*;

final class ShelfView extends ScrollView {
    private final MainActivity host;
    private final Library library;
    private final Palette colors;
    private final List<Book> books;
    private final LinearLayout body;
    private boolean managing;

    ShelfView(MainActivity host, Library library, List<Book> books, int scrollPosition, boolean managing) {
        super(host);
        this.host = host;
        this.library = library;
        this.books = books;
        colors = Palette.of(library);
        this.managing = managing && !books.isEmpty();
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(colors.paper);
        body = column(host);
        pad(body, 20, 14, 20, 32);
        addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        render(scrollPosition);
    }

    boolean isManaging() {
        return managing;
    }

    boolean back() {
        if (!managing) return false;
        managing = false;
        render(getScrollY());
        return true;
    }

    private void render(int targetScroll) {
        body.removeAllViews();
        LinearLayout top = row(host);
        TextView heading = title(host, "书架", 30, colors.ink);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(heading, flex(host, WRAP));
        top.addView(button(host, R.drawable.g_search, "搜书", colors.ink, host::showSearch));
        LinearLayout add = row(host);
        pad(add, 10, 0, 6, 0);
        add.addView(icon(host, R.drawable.g_add, colors.accent), lp(host, 21, 21));
        space(add, 3);
        TextView importLabel = text(host, "导入", 15, colors.accent);
        importLabel.setTypeface(BOLD);
        add.addView(importLabel);
        action(add, 0, 20, host::chooseBook);
        add.setContentDescription("导入本地 TXT 或 EPUB");
        top.addView(add, lp(host, WRAP, 48));
        space(top, 4);
        top.addView(button(host, R.drawable.g_settings, "应用设置", colors.ink, host::showSettings));
        body.addView(top);
        if (!books.isEmpty()) {
            space(body, 14);
            body.addView(resume(books.get(0)));
        }
        boolean hasBooks = !books.isEmpty();
        space(body, hasBooks ? 14 : 26);
        LinearLayout section = row(host);
        TextView sectionName = text(host, "全部藏书", 13, colors.muted);
        sectionName.setLetterSpacing(.1f);
        sectionName.setTypeface(BOLD);
        section.addView(sectionName, flex(host, WRAP));
        section.addView(text(host, books.size() + " 本书", 13, colors.muted));
        if (hasBooks) {
            space(section, 6);
            TextView manage = text(host, managing ? "完成" : "管理", 14, colors.dark ? colors.accent : 0xFFAC381F);
            manage.setTypeface(BOLD);
            manage.setGravity(Gravity.CENTER);
            pad(manage, 10, 0, 10, 0);
            manage.setContentDescription(managing ? "退出书架管理" : "管理书架书籍");
            action(manage, 0, 10, () -> {
                managing = !managing;
                render(getScrollY());
            });
            section.addView(manage, lp(host, WRAP, 48));
        }
        body.addView(section);
        if (managing) {
            TextView hint = text(host, "点按书架上的书即可删除。", 13, colors.muted);
            pad(hint, 0, 2, 0, 0);
            body.addView(hint);
            space(body, 12);
        } else {
            space(body, hasBooks ? 4 : 14);
        }
        for (int i = 0; i < books.size(); i += 3) {
            LinearLayout line = row(host);
            line.setGravity(Gravity.TOP);
            for (int col = 0; col < 3; col++) {
                if (col > 0) space(line, 14);
                View item = i + col < books.size() ? tile(books.get(i + col)) : new Space(host);
                line.addView(item, flex(host, WRAP));
            }
            body.addView(line);
            space(body, 24);
        }
        if (books.isEmpty()) {
            TextView empty = text(host, "书架空了。点右上角「搜书」或「导入」添加书籍。", 15, colors.muted);
            empty.setLineSpacing(dp(host, 5), 1);
            body.addView(empty);
        }
        if (targetScroll > 0) post(() -> scrollTo(0, targetScroll));
    }

    private View resume(Book book) {
        ReadingState state = library.state(book.id);
        LinearLayout panel = row(host);
        if (managing) {
            action(panel, colors.bar, 16, () -> host.confirmDelete(book, false));
            panel.setContentDescription("删除《" + book.title + "》");
        } else {
            action(panel, colors.bar, 16, () -> host.open(book.id, -1));
            panel.setOnLongClickListener(v -> {
                host.confirmDelete(book, false);
                return true;
            });
        }
        pad(panel, 14, 14, 14, 14);
        panel.addView(new CoverView(host, book, !state.folds.isEmpty(), library.cover(book.id)), lp(host, 62, 88));
        space(panel, 14);
        LinearLayout meta = column(host);
        String caption = managing ? "轻点删除" : (state.opened == 0 ? "开始阅读" : "继续阅读");
        TextView tag = text(host, caption, 12, colors.accent);
        tag.setLetterSpacing(.14f);
        tag.setTypeface(BOLD);
        meta.addView(tag);
        space(meta, 4);
        meta.addView(title(host, book.title, 17, colors.ink));
        space(meta, 4);
        String chapter = library.prefs.getString("chapter." + book.id, book.author);
        meta.addView(label(host, chapter, 13, colors.muted));
        space(meta, 8);
        ProgressBar progress = new ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(colors.accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(colors.line));
        progress.setProgress(state.percent);
        meta.addView(progress, lp(host, MATCH, 5));
        space(meta, 4);
        meta.addView(text(host, state.percent == 100 ? "已读完" : "已读 " + state.percent + "%", 12, colors.muted));
        panel.addView(meta, flex(host, WRAP));
        space(panel, 12);
        if (managing) {
            panel.addView(icon(host, R.drawable.g_close, colors.dark ? colors.accent : 0xFFAC381F), lp(host, 20, 20));
        } else {
            panel.addView(icon(host, R.drawable.g_next, colors.muted), lp(host, 20, 20));
        }
        return panel;
    }

    private View tile(Book book) {
        ReadingState state = library.state(book.id);
        LinearLayout tile = column(host);
        if (managing) {
            action(tile, 0, 6, () -> host.confirmDelete(book, false));
            tile.setContentDescription("删除《" + book.title + "》");
        } else {
            action(tile, 0, 6, () -> host.open(book.id, -1));
            tile.setOnLongClickListener(v -> {
                host.confirmDelete(book, false);
                return true;
            });
        }
        FrameLayout cover = new FrameLayout(host);
        cover.addView(new CoverView(host, book, !state.folds.isEmpty(), library.cover(book.id)), new FrameLayout.LayoutParams(MATCH, WRAP));
        if (managing) {
            ImageView badge = icon(host, R.drawable.g_close, colors.dark ? colors.paper : 0xFFFFFFFF);
            pad(badge, 5, 5, 5, 5);
            GradientDrawable badgeBg = shape(host, colors.dark ? colors.accent : 0xFFB53922, 12);
            badgeBg.setStroke(dp(host, 1), colors.paper);
            badge.setBackground(badgeBg);
            FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(
                    dp(host, 24), dp(host, 24), Gravity.TOP | Gravity.END);
            badgeParams.topMargin = dp(host, 6);
            badgeParams.setMarginEnd(dp(host, 6));
            cover.addView(badge, badgeParams);
        }
        tile.addView(cover, lp(host, MATCH, WRAP));
        space(tile, 8);
        TextView title = label(host, book.title, 13, colors.ink);
        title.setTypeface(BOLD);
        tile.addView(title);
        space(tile, 3);
        String caption = book.author.isEmpty() ? "本地导入" : book.author;
        if (state.opened > 0) caption = state.percent == 100 ? "已读完" : "已读 " + state.percent + "%";
        int captionColor = colors.muted;
        if (managing) {
            caption = "轻点删除";
            captionColor = colors.dark ? colors.accent : 0xFFAC381F;
        }
        tile.addView(label(host, caption, 12, captionColor));
        return tile;
    }
}
