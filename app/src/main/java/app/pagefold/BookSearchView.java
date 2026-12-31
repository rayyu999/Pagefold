package app.pagefold;

import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.io.*;
import java.net.SocketTimeoutException;
import java.util.*;
import java.util.concurrent.*;

import static app.pagefold.Ui.*;

final class BookSearchView extends LinearLayout {
    private static final ExecutorService WORK = Executors.newFixedThreadPool(4);
    private static final ExecutorService TRANSFER = Executors.newSingleThreadExecutor();
    private static final ExecutorService CANCEL = Executors.newSingleThreadExecutor();
    private final MainActivity host;
    private final Library library;
    private final Palette colors;
    private final EditText input;
    private final ScrollView scroll;
    private final LinearLayout results, notice;
    private final LinearLayout tabs;
    private final List<OnlineBooks.Entry> local = new ArrayList<>();
    private final List<Section> sections = new ArrayList<>();
    private final Set<Job> requests = new HashSet<>();
    private String term = "";
    private boolean platform, localError;
    private Job download;

    private enum Channel { OPDS, WIKI, GUTENBERG }

    private static final class Section {
        final Channel channel;
        final Opds source; // null for WIKI and GUTENBERG
        final List<OnlineBooks.Entry> books = new ArrayList<>();
        final Set<String> visited = new HashSet<>();
        String next, error;
        int offset, visible;
        boolean loading;

        Section(Channel channel, Opds source) {
            this.channel = channel;
            this.source = source;
        }
        String name() {
            if (channel == Channel.OPDS) return source.name;
            return channel == Channel.GUTENBERG ? "古登堡计划" : "中文维基文库";
        }
        boolean more() { return visible < books.size() || (channel == Channel.WIKI ? offset >= 0 : next != null); }
        void revealBatch() { visible = Math.min(visible + 50, books.size()); }
    }

    private static final class Job {
        final BookDownload client = new BookDownload();
        Future<?> task;

        void cancel() {
            task.cancel(true);
            // Disconnect may wait on a socket. Never make the UI wait for it.
            CANCEL.execute(client::cancel);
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
        header.addView(link("书库", this::manage), lp(host, 60, 48));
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
        input.setHint("输入书名或作者");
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
        tabs = row(host);
        addView(tabs);
        renderTabs();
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

    private void manage() {
        hideKeyboard();
        if (download != null) {
            toast(host, "请先完成或取消下载");
            return;
        }
        new BookLibraries(host, library, () -> {
            if (!platform) reset();
        }).show();
    }

    private void renderTabs() {
        tabs.removeAllViews();
        for (boolean external : new boolean[]{false, true}) {
            boolean selected = platform == external;
            TextView tab = text(host, external ? "平台阅读" : "可导入", 15, selected ? colors.ink : colors.muted);
            tab.setGravity(Gravity.CENTER);
            tab.setSelected(selected);
            if (selected) tab.setTypeface(BOLD);
            action(tab, selected ? colors.bar : 0, 10, () -> select(external));
            tabs.addView(tab, flex(host, 44));
        }
    }

    private void select(boolean external) {
        if (platform == external) return;
        if (download != null) {
            toast(host, "请先完成或取消下载");
            return;
        }
        platform = external;
        renderTabs();
        if (term.isEmpty() || !term.equals(OnlineBooks.query(queryText()))) reset();
        else search();
    }

    private void reset() {
        cancel();
        term = "";
        results.removeAllViews();
        notice.removeAllViews();
        scroll.scrollTo(0, 0);
        suggestions();
    }

    private void suggestions() {
        space(results, 12);
        results.addView(title(host, "试试这些书", 18, colors.ink));
        space(results, 14);
        String[][] titles = platform
                ? new String[][]{{"彼得林奇", "三体", "刘慈欣"}, {"成功投资", "聪明的投资者", "理财"}}
                : new String[][]{{"财经", "定投改变命运", "finance"}, {"天工开物", "红楼梦", "荷塘月色"},
                    {"彼得林奇", "三体", "成功投资"}};
        for (String[] group : titles) {
            LinearLayout line = row(host);
            for (String name : group) {
                if (line.getChildCount() != 0) space(line, 9);
                TextView option = text(host, name, 14, colors.ink);
                option.setGravity(Gravity.CENTER);
                option.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                action(option, colors.bar, 12, () -> { setQuery(name); search(); });
                line.addView(option, flex(host, 48));
            }
            results.addView(line);
            space(results, 9);
        }
        space(results, 17);
        if (platform) {
            results.addView(title(host, "在微信读书阅读", 18, colors.ink));
            note("搜索时将关键词发给微信读书。点选作品在平台打开，可能需要登录或购买。");
        } else {
            results.addView(title(host, "在折角阅读", 18, colors.ink));
            note("财经与管理、传硕公版书和开源古籍库在本机匹配。下载后可离线读。");
            int count = 0;
            for (Opds source : BookLibraries.read(library.prefs)) if (source.enabled) count++;
            note(count == 0 ? "在「书库」添加自己的 OPDS 目录。搜索时会把关键词发给中文维基文库和古登堡计划。"
                    : "搜索会查询中文维基文库、古登堡计划和 " + count + " 个已启用的书库，可能发送关键词。");
            note("想找更多版本？搜索后切换到「平台阅读」，用同一关键词查微信读书。");
        }
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = host.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private interface Query<T> {
        T run(BookDownload client) throws Exception;
    }

    private <T> void lookup(Query<T> query, java.util.function.Consumer<T> success,
                            java.util.function.Consumer<Exception> failure) {
        Job job = new Job();
        requests.add(job);
        job.task = WORK.submit(() -> {
            try {
                T data = query.run(job.client);
                complete(job, () -> success.accept(data));
            } catch (Exception error) {
                complete(job, () -> failure.accept(error));
            }
        });
    }

    private void complete(Job request, Runnable action) {
        host.runOnUiThread(() -> {
            if (!isAttachedToWindow() || host.isFinishing() || host.isDestroyed()) return;
            if (requests.remove(request) || request == download) action.run();
        });
    }

    private void search() {
        String name = OnlineBooks.query(queryText());
        if (name.replace("\"", "").trim().isEmpty()) {
            input.setError("请输入书名或作者");
            return;
        }
        hideKeyboard();
        requestFocus();
        cancel();
        term = name;
        notice.removeAllViews();
        results.removeAllViews();
        scroll.scrollTo(0, 0);
        if (platform) {
            platformSearch(name);
            return;
        }
        local.clear();
        sections.clear();
        localError = false;
        lookup(client -> OnlineBooks.catalog(host.getAssets().open("chuanshuo-index.txt"), name),
                this::addLocal, error -> localFailure());
        lookup(client -> OnlineBooks.shuCatalog(host.getAssets().open("shu-index.txt"), name),
                this::addLocal, error -> localFailure());
        lookup(client -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    host.getAssets().open("open-books.xml"), java.nio.charset.StandardCharsets.UTF_8))) {
                StringBuilder xml = new StringBuilder();
                for (String line; (line = reader.readLine()) != null;) xml.append(line).append('\n');
                return Opds.builtin(xml.toString(), name);
            }
        }, this::addLocal, error -> localFailure());
        for (Opds source : BookLibraries.read(library.prefs)) {
            if (source.enabled) sections.add(new Section(Channel.OPDS, source));
        }
        sections.add(new Section(Channel.WIKI, null));
        sections.add(new Section(Channel.GUTENBERG, null));
        for (Section section : sections) more(section);
        render();
    }

    private static int localRank(OnlineBooks.Kind kind) {
        if (kind == OnlineBooks.Kind.PINNED) return 0;
        if (kind == OnlineBooks.Kind.CHUANSHUO) return 1;
        return 2;
    }

    private void addLocal(List<OnlineBooks.Entry> matches) {
        Set<String> keys = new HashSet<>();
        for (OnlineBooks.Entry existing : local) keys.add(existing.key);
        for (OnlineBooks.Entry entry : matches) if (keys.add(entry.key)) local.add(entry);
        local.sort(Comparator.comparingInt(e -> localRank(e.kind)));
        render();
    }

    private void localFailure() {
        localError = true;
        render();
    }

    private void more(Section section) {
        if (section.loading) return;
        if (section.visible < section.books.size()) {
            section.revealBatch();
            return;
        }
        section.error = null;
        section.loading = true;
        String name = term;
        if (section.channel == Channel.WIKI) {
            int offset = section.offset;
            lookup(client -> client.search(name, offset), page -> {
                section.offset = page.next > offset ? page.next : -1;
                append(section, page.books);
            }, error -> failed(section, error));
        } else if (section.channel == Channel.GUTENBERG) {
            String next = section.next;
            lookup(client -> client.gutenberg(name, next), page -> {
                if (next == null) section.visited.add(OnlineBooks.gutenbergUrl(name));
                section.visited.add(page.url);
                section.next = section.visited.contains(page.next) ? null : page.next;
                append(section, page.books);
            }, error -> failed(section, error));
        } else {
            String next = section.next;
            lookup(client -> client.catalog(section.source, name, next), page -> {
                if (next == null) section.visited.add(section.source.start(name));
                section.visited.add(page.url);
                section.next = section.visited.contains(page.next) ? null : page.next;
                append(section, page.books);
            }, error -> failed(section, error));
        }
    }

    private void append(Section section, List<OnlineBooks.Entry> entries) {
        section.loading = false;
        Set<String> keys = new HashSet<>();
        for (OnlineBooks.Entry entry : section.books) keys.add(entry.key);
        for (OnlineBooks.Entry entry : entries) if (keys.add(entry.key)) section.books.add(entry);
        section.revealBatch();
        render();
    }

    private void failed(Section section, Exception error) {
        section.loading = false;
        section.error = error instanceof SocketTimeoutException ? "查询超时" : "暂时无法查询，请检查网络和书源";
        String reason = error.getMessage();
        if (reason != null && (reason.startsWith("书库") || reason.startsWith("请填写 OPDS")
                || reason.startsWith("暂时无法读取古登堡"))) section.error = reason;
        render();
    }

    private void render() {
        results.removeAllViews();
        boolean empty = local.isEmpty();
        boolean finished = requests.isEmpty();
        boolean failed = localError;
        for (Section section : sections) {
            if (!section.books.isEmpty()) empty = false;
            if (section.error != null) failed = true;
        }
        if (empty && finished) {
            note(failed ? "已查到的结果中没有可导入的版本。" : "本页没有可导入的版本。可换关键词，或添加自己的书库。");
            results.addView(link("在微信读书查找「" + term + "」", () -> select(true)), lp(host, MATCH, 48));
        }
        for (Section section : sections) {
            if (section.channel == Channel.OPDS) renderSection(section);
        }
        for (OnlineBooks.Entry entry : local) addBook(entry);
        if (localError) note("部分内置书目暂时无法读取。");
        for (Section section : sections) {
            if (section.channel != Channel.OPDS) renderSection(section);
        }
    }

    private void renderSection(Section section) {
        for (int i = 0; i < section.visible; i++) addBook(section.books.get(i));
        if (section.error != null) {
            note(section.name() + " · " + section.error);
            results.addView(link("重试", () -> { more(section); render(); }), lp(host, MATCH, 48));
        } else if (section.loading) {
            note("正在查询" + section.name() + "…");
        } else if (section.more()) {
            results.addView(link("查看更多 · " + section.name(), () -> { more(section); render(); }), lp(host, MATCH, 48));
        }
        if (section.channel == Channel.WIKI && !section.books.isEmpty()) note("维基文库的结果可能是全书、分卷或单篇。");
    }

    private void platformSearch(String name) {
        note("正在查询微信读书…");
        lookup(client -> client.platform(name), books -> {
            results.removeAllViews();
            note(books.isEmpty() ? "微信读书暂无匹配作品。" : "以下作品在微信读书打开，可能需要登录或购买。");
            for (PlatformBooks.Item item : books) {
                addRow(item.title, item.author, "微信读书", "去阅读", () -> openExternal(item.url));
            }
            platformLink(name);
        }, error -> {
            results.removeAllViews();
            note("暂时无法查询微信读书，请稍后重试。");
            results.addView(link("重试", this::search), lp(host, MATCH, 48));
            platformLink(name);
        });
    }

    private void platformLink(String name) {
        results.addView(link("到微信读书查看全部结果", () -> openExternal(PlatformBooks.searchUrl(name))),
                lp(host, MATCH, 48));
    }

    private void openExternal(String url) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException error) {
            toast(host, "设备上没有可打开此链接的应用");
        }
    }

    private void addBook(OnlineBooks.Entry entry) {
        String label = library.onlineId(entry) == null ? "下载并导入" : "继续阅读";
        addRow(entry.title, entry.author, entry.source() + "  ·  " + entry.formatLabel(), label, () -> {
            if (download != null) return;
            hideKeyboard();
            if (library.onlineId(entry) == null) startDownload(entry);
            else host.openOnline(entry);
        });
    }

    private void addRow(String name, String author, String source, String label, Runnable click) {
        LinearLayout item = row(host);
        pad(item, 2, 14, 0, 14);
        LinearLayout info = column(host);
        TextView title = text(host, name, 17, colors.ink);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(serif(host), Typeface.BOLD);
        info.addView(title);
        if (!author.isEmpty()) {
            space(info, 5);
            info.addView(label(host, author, 13, colors.muted));
        }
        space(info, 6);
        info.addView(text(host, source, 12, colors.muted));
        item.addView(info, flex(host, WRAP));
        space(item, 6);
        TextView open = link(label, click);
        open.setContentDescription(label + "《" + name + "》，" + source);
        open.setEnabled(download == null);
        if (download != null) open.setAlpha(.5f);
        item.addView(open, lp(host, platform ? 72 : 96, 48));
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
        current.task = TRANSFER.submit(() -> {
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
        for (Job job : requests) job.cancel();
        requests.clear();
        if (download != null) download.cancel();
        download = null;
    }

    @Override protected void onDetachedFromWindow() {
        cancel();
        hideKeyboard();
        super.onDetachedFromWindow();
    }
}
