package app.pagefold;

import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.*;
import java.util.concurrent.*;

import static app.pagefold.Ui.*;

final class BookSearchView extends LinearLayout {
    private static final ExecutorService WORK = Executors.newFixedThreadPool(3);
    private final MainActivity host;
    private final Library library;
    private final Palette colors;
    private final EditText input;
    private final ScrollView scroll;
    private final LinearLayout results, notice;
    private final List<OnlineBooks.Entry> local = new ArrayList<>(), wiki = new ArrayList<>();
    private String term = "", wikiError = "";
    private boolean localError, wikiLoading;
    private int next, generation;
    private Job lookup, download;
    private Future<?> matching;

    private static final class Job {
        final BookDownload client = new BookDownload();
        Future<?> task;

        void cancel() {
            task.cancel(true);
            // Disconnect may wait on a socket. Never make the UI wait for it.
            WORK.execute(client::cancel);
        }
    }

    BookSearchView(MainActivity host, Library library) {
        super(host);
        this.host = host;
        this.library = library;
        colors = Palette.of(library);
        setOrientation(VERTICAL);
        setBackgroundColor(colors.paper);
        setFocusableInTouchMode(true);
        pad(this, 20, 10, 20, 0);

        LinearLayout header = row(host);
        header.addView(button(host, R.drawable.g_prev, "返回书架", colors.ink, host::showShelf));
        header.addView(title(host, "搜书", 23, colors.ink), flex(host, 52));
        addView(header);
        space(this, 15);

        LinearLayout form = row(host);
        input = new EditText(host);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        input.setTextSize(16);
        input.setTextColor(colors.ink);
        input.setHintTextColor(colors.muted);
        input.setHint("输入书名");
        input.setBackground(shape(host, colors.bar, 12));
        pad(input, 14, 0, 12, 0);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH && (event == null
                    || event.getKeyCode() != KeyEvent.KEYCODE_ENTER || event.getAction() != KeyEvent.ACTION_DOWN)) {
                return false;
            }
            search();
            return true;
        });
        form.addView(input, flex(host, 48));
        space(form, 10);
        TextView submit = text(host, "搜索", 15, colors.dark ? colors.paper : 0xFFFFFFFF);
        submit.setGravity(Gravity.CENTER);
        submit.setTypeface(BOLD);
        action(submit, colors.dark ? colors.accent : 0xFFB53922, 12, this::search);
        form.addView(submit, lp(host, 72, 48));
        addView(form);
        space(this, 10);
        notice = row(host);
        notice.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(notice);
        scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        results = column(host);
        pad(results, 0, 8, 0, 28);
        scroll.addView(results, new ScrollView.LayoutParams(MATCH, WRAP));
        addView(scroll, fill());
        suggestions();
    }

    String queryText() { return input.getText().toString(); }

    void setQuery(String value) {
        input.setText(value);
        input.setSelection(input.length());
    }

    private TextView link(String name, Runnable click) {
        TextView label = text(host, name, 14, colors.dark ? colors.accent : 0xFFAC381F);
        label.setTypeface(BOLD);
        label.setGravity(Gravity.CENTER);
        action(label, 0, 10, click);
        return label;
    }

    private void note(String message) {
        TextView label = text(host, message, 13, colors.muted);
        label.setLineSpacing(dp(host, 5), 1);
        pad(label, 2, 8, 2, 8);
        results.addView(label);
    }

    private void suggestions() {
        space(results, 12);
        results.addView(title(host, "试试这些书", 18, colors.ink));
        space(results, 14);
        String[][] titles = {{"红楼梦", "西游记", "三国演义"}, {"荷塘月色", "狂人日记", "史记"}};
        for (String[] group : titles) {
            LinearLayout line = row(host);
            for (String name : group) {
                if (line.getChildCount() != 0) space(line, 9);
                TextView option = text(host, name, 14, colors.ink);
                option.setGravity(Gravity.CENTER);
                action(option, colors.bar, 12, () -> { setQuery(name); search(); });
                line.addView(option, flex(host, 48));
            }
            results.addView(line);
            space(results, 9);
        }
        space(results, 17);
        results.addView(title(host, "书源", 18, colors.ink));
        space(results, 5);
        note("传硕公版书 · 在本机匹配 199 部中文作品，选中后从 GitHub 下载。");
        note("中文维基文库 · 搜索时会将书名发给维基文库。结果可能是全书、分卷或单篇。");
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = host.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void search() {
        String name = OnlineBooks.query(queryText());
        if (name.replace("\"", "").trim().isEmpty()) {
            input.setError("请输入书名");
            return;
        }
        hideKeyboard();
        requestFocus();
        cancel();
        term = name;
        local.clear();
        wiki.clear();
        localError = false;
        next = 0;
        notice.removeAllViews();
        scroll.scrollTo(0, 0);
        int current = generation;
        matching = WORK.submit(() -> {
            List<OnlineBooks.Entry> matches;
            try {
                matches = OnlineBooks.catalog(host.getAssets().open("chuanshuo-index.txt"), name);
            } catch (IOException error) {
                matches = null;
            }
            List<OnlineBooks.Entry> found = matches;
            host.runOnUiThread(() -> {
                if (current != generation || !isAttachedToWindow()) return;
                if (found == null) localError = true;
                else local.addAll(found);
                matching = null;
                render();
            });
        });
        more();
    }

    private void more() {
        final int offset = next;
        final String name = term;
        wikiError = "";
        wikiLoading = true;
        Job current = new Job();
        lookup = current;
        current.task = WORK.submit(() -> {
            try {
                OnlineBooks.Page page = current.client.search(name, offset);
                complete(current, () -> {
                    wikiLoading = false;
                    Set<String> keys = new HashSet<>();
                    for (OnlineBooks.Entry entry : wiki) keys.add(entry.key);
                    for (OnlineBooks.Entry entry : page.books) if (keys.add(entry.key)) wiki.add(entry);
                    next = page.next > offset ? page.next : -1;
                    render();
                });
            } catch (Exception e) {
                complete(current, () -> {
                    wikiLoading = false;
                    wikiError = e instanceof SocketTimeoutException ? "维基文库查询超时" : "暂时无法查询维基文库";
                    render();
                });
            }
        });
        render();
    }

    private void complete(Job request, Runnable action) {
        host.runOnUiThread(() -> {
            if (!isAttachedToWindow() || host.isFinishing() || host.isDestroyed()) return;
            if (request == lookup || request == download) action.run();
        });
    }

    private void render() {
        results.removeAllViews();
        for (OnlineBooks.Entry entry : local) addBook(entry);
        if (localError) note("暂时无法读取传硕书目。");
        for (OnlineBooks.Entry entry : wiki) addBook(entry);
        if (!wikiError.isEmpty()) {
            note(wikiError + "，请检查网络后重试。");
            results.addView(link("重试", this::more), lp(host, MATCH, 48));
        } else if (wikiLoading) {
            note("正在查询中文维基文库…");
        } else if (next >= 0) {
            results.addView(link("查看更多", this::more), lp(host, MATCH, 48));
        } else if (local.isEmpty() && wiki.isEmpty() && matching == null) {
            note("没找到《" + term + "》，试试书名中的几个字。");
        }
        if (!wiki.isEmpty()) note("维基文库的结果可能是全书、分卷或单篇。");
    }

    private void addBook(OnlineBooks.Entry entry) {
        String id = library.onlineId(entry);
        LinearLayout item = row(host);
        pad(item, 2, 12, 0, 12);
        LinearLayout info = column(host);
        TextView title = text(host, entry.title, 17, colors.ink);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(SERIF, Typeface.BOLD);
        info.addView(title);
        space(info, 6);
        info.addView(text(host, entry.source() + "  ·  EPUB", 12, colors.muted));
        item.addView(info, flex(host, WRAP));
        space(item, 6);
        TextView open = link(id == null ? "下载并导入" : "继续阅读", () -> {
            if (download != null) return;
            hideKeyboard();
            if (library.onlineId(entry) == null) startDownload(entry);
            else host.openOnline(entry);
        });
        open.setContentDescription(open.getText() + "《" + entry.title + "》，" + entry.source());
        open.setEnabled(download == null);
        if (download != null) open.setAlpha(.5f);
        item.addView(open, lp(host, 96, 48));
        results.addView(item);
        View divider = new View(host);
        divider.setBackgroundColor(colors.line);
        results.addView(divider, lp(host, MATCH, 1));
    }

    void offerDownload() {
        notice.removeAllViews();
        notice.addView(text(host, "本地副本无法读取，请重新下载。", 14, colors.muted), flex(host, 48));
        render();
    }

    private void startDownload(OnlineBooks.Entry entry) {
        Job current = new Job();
        download = current;
        notice.removeAllViews();
        notice.addView(label(host, "正在下载《" + entry.title + "》…", 14, colors.muted), flex(host, 48));
        notice.addView(link("取消", () -> {
            current.cancel();
            download = null;
            notice.removeAllViews();
            render();
        }), lp(host, 64, 48));
        render();
        current.task = WORK.submit(() -> {
            try {
                Book book = current.client.fetch(entry, host.getCacheDir());
                complete(current, () -> {
                    download = null;
                    notice.removeAllViews();
                    render();
                    host.importDownload(entry, book);
                });
            } catch (Exception e) {
                complete(current, () -> {
                    download = null;
                    notice.removeAllViews();
                    String message = e instanceof SocketTimeoutException ? "下载超时，请重试" : "下载或导入失败，请重试";
                    if (e instanceof IOException && e.getMessage() != null && e.getMessage().matches(".*[一-龥].*")) {
                        message = e.getMessage();
                    }
                    notice.addView(text(host, message, 14, colors.muted), flex(host, WRAP));
                    notice.addView(link("重试", () -> startDownload(entry)), lp(host, 64, 48));
                    render();
                });
            }
        });
    }

    private void cancel() {
        generation++;
        if (matching != null) matching.cancel(true);
        if (lookup != null) lookup.cancel();
        if (download != null) download.cancel();
        lookup = download = null;
        matching = null;
    }

    @Override protected void onDetachedFromWindow() {
        cancel();
        hideKeyboard();
        super.onDetachedFromWindow();
    }
}
