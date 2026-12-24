package app.pagefold;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.util.List;
import static app.pagefold.Ui.*;

final class ShelfView extends ScrollView {
    private final MainActivity host;
    private final Library library;
    private final Palette colors;

    ShelfView(MainActivity host, Library library, List<Book> books, int scrollPosition) {
        super(host);
        this.host = host;
        this.library = library;
        colors = Palette.of(library);
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(colors.paper);
        LinearLayout body = column(host);
        pad(body, 20, 14, 20, 32);
        addView(body, new ScrollView.LayoutParams(MATCH, WRAP));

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
        space(body, 26);
        LinearLayout section = row(host);
        TextView sectionName = text(host, "全部藏书", 13, colors.muted);
        sectionName.setLetterSpacing(.1f);
        sectionName.setTypeface(BOLD);
        section.addView(sectionName, flex(host, WRAP));
        section.addView(text(host, books.size() + " 本书", 13, colors.muted));
        body.addView(section);
        space(body, 14);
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
            body.addView(text(host, "点击右上角「导入」，选择一本 TXT 或 EPUB。", 15, colors.muted));
        }
        if (scrollPosition > 0) post(() -> scrollTo(0, scrollPosition));
    }

    private View resume(Book book) {
        ReadingState state = library.state(book.id);
        LinearLayout panel = row(host);
        action(panel, colors.bar, 16, () -> host.open(book.id, -1));
        pad(panel, 14, 14, 14, 14);
        panel.addView(new CoverView(host, book, !state.folds.isEmpty()), lp(host, 62, 88));
        space(panel, 14);
        LinearLayout meta = column(host);
        String caption = state.opened == 0 ? "开始阅读" : "继续阅读";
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
        panel.addView(icon(host, R.drawable.g_next, colors.muted), lp(host, 20, 20));
        return panel;
    }

    private View tile(Book book) {
        ReadingState state = library.state(book.id);
        LinearLayout tile = column(host);
        action(tile, 0, 6, () -> host.open(book.id, -1));
        tile.addView(new CoverView(host, book, !state.folds.isEmpty()), lp(host, MATCH, WRAP));
        space(tile, 8);
        TextView title = label(host, book.title, 13, colors.ink);
        title.setTypeface(BOLD);
        tile.addView(title);
        space(tile, 3);
        String caption = book.author.isEmpty() ? "本地导入" : book.author;
        if (state.opened > 0) caption = state.percent == 100 ? "已读完" : "已读 " + state.percent + "%";
        tile.addView(label(host, caption, 12, colors.muted));
        return tile;
    }
}
