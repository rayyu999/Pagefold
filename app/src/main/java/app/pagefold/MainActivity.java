package app.pagefold;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;

import java.io.IOException;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int PICK_BOOK = 41;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private Library library;
    private ReaderView reader;
    private ShelfView shelf;
    private SettingsView settings;
    private BookSearchView search;
    private boolean busy, shelfManaging;
    private Uri pendingImport;
    private int scrollPosition;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        library = new Library(this);
        root = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left = insets.getSystemWindowInsetLeft(), top = insets.getSystemWindowInsetTop();
            int right = insets.getSystemWindowInsetRight(), bottom = insets.getSystemWindowInsetBottom();
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                DisplayCutout cutout = insets.getDisplayCutout();
                left = Math.max(left, cutout.getSafeInsetLeft());
                right = Math.max(right, cutout.getSafeInsetRight());
                top = Math.max(top, cutout.getSafeInsetTop());
                bottom = Math.max(bottom, cutout.getSafeInsetBottom());
            }
            view.setPadding(left, top, right, bottom);
            return insets;
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        paper(Palette.of(library).paper, Palette.of(library).dark);
        if (saved != null) {
            pendingImport = saved.getParcelable("pendingImport");
            shelfManaging = saved.getBoolean("shelfManage");
        }
        String current = saved == null ? null : saved.getString("reader");
        if (current != null) open(current, -1);
        else if (saved != null && saved.containsKey("search")) {
            scrollPosition = saved.getInt("shelfScroll");
            showSearch();
            search.setQuery(saved.getString("search"));
        } else if (saved != null && saved.getBoolean("settings")) {
            scrollPosition = saved.getInt("shelfScroll");
            showSettings();
        } else showShelf();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("settings", settings != null);
        state.putBoolean("shelfManage", shelf != null && shelf.isManaging());
        state.putInt("shelfScroll", scrollPosition);
        if (search != null) state.putString("search", search.queryText());
        if (reader != null) state.putString("reader", reader.book.id);
        if (pendingImport != null) state.putParcelable("pendingImport", pendingImport);
        super.onSaveInstanceState(state);
    }

    void paper(int color, boolean dark) {
        root.setBackgroundColor(color);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
            return;
        }
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    void showSearch() {
        if (busy || search != null) return;
        shelfManaging = false;
        if (shelf != null) scrollPosition = shelf.getScrollY();
        root.removeAllViews();
        shelf = null;
        search = new BookSearchView(this, library);
        root.addView(search);
    }

    void openOnline(OnlineBooks.Entry entry) {
        load("正在打开", () -> library.openOnline(entry), book -> {
            if (book == null) search.offerDownload();
            else read(book, -1);
        });
    }

    void importDownload(OnlineBooks.Entry entry, Book book) {
        load("正在加入书架", () -> library.addOnline(entry, book), saved -> {
            scrollPosition = 0;
            read(saved, library.state(saved.id).opened == 0 ? entry.firstPage(saved) : -1);
        });
    }

    void showSettings() {
        if (busy || settings != null) return;
        shelfManaging = false;
        if (shelf != null) scrollPosition = shelf.getScrollY();
        root.removeAllViews();
        shelf = null;
        settings = new SettingsView(this, library);
        root.addView(settings);
    }

    void showShelf() {
        if (busy) return;
        if (search != null) {
            root.removeAllViews();
            search = null;
        }
        if (settings != null) {
            settings.cancel();
            settings = null;
            root.removeAllViews();
        }
        reader = null;
        paper(Palette.of(library).paper, Palette.of(library).dark);
        load("正在整理书架", library::shelf, books -> {
            root.removeAllViews();
            shelf = new ShelfView(this, library, books, scrollPosition, shelfManaging);
            shelfManaging = shelf.isManaging();
            root.addView(shelf);
        });
    }

    void open(String id, int position) {
        load("正在打开", () -> library.open(id), book -> read(book, position));
    }

    private void read(Book book, int position) {
        search = null;
        shelfManaging = false;
        if (shelf != null) {
            scrollPosition = shelf.getScrollY();
            shelf = null;
        }
        root.removeAllViews();
        reader = new ReaderView(this, library, book, position);
        root.addView(reader);
    }

    void chooseBook() {
        if (busy) return;
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"text/plain", "application/epub+zip", "application/octet-stream", "application/zip"});
        try {
            startActivityForResult(picker, PICK_BOOK);
        } catch (ActivityNotFoundException e) {
            Ui.toast(this, "设备上没有可用的文件选择器");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_BOOK || result != RESULT_OK || data == null || data.getData() == null) return;
        pendingImport = data.getData();
        importIfReady();
    }

    private void importIfReady() {
        if (busy || pendingImport == null) return;
        Uri uri = pendingImport;
        pendingImport = null;
        load("正在导入书籍", () -> library.importBook(uri), book -> {
            read(book, -1);
            scrollPosition = 0;
        });
    }

    void confirmDelete(Book book, boolean fromReader) {
        if (busy || book == null) return;
        String message = book.isSample()
                ? "将从书架删除本书，并清除它的阅读进度和折角。"
                : "将从书架删除本地副本、阅读进度和折角，不影响设备上的原文件。";
        new AlertDialog.Builder(this)
                .setTitle("删除《" + book.title + "》？")
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> deleteBook(book, fromReader))
                .show();
    }

    private void deleteBook(Book book, boolean fromReader) {
        if (busy) return;
        boolean keepManaging = !fromReader && shelf != null && shelf.isManaging();
        if (fromReader) scrollPosition = 0;
        else if (shelf != null) scrollPosition = shelf.getScrollY();
        load("正在删除书籍", "删除失败", () -> {
            library.delete(book.id);
            return library.shelf();
        }, books -> {
            reader = null;
            search = null;
            settings = null;
            paper(Palette.of(library).paper, Palette.of(library).dark);
            root.removeAllViews();
            shelf = new ShelfView(this, library, books, scrollPosition, keepManaging);
            shelfManaging = shelf.isManaging();
            root.addView(shelf);
            Ui.toast(this, "已删除《" + book.title + "》");
        });
    }

    private <T> void load(String label, Callable<T> task, java.util.function.Consumer<T> done) {
        load(label, "读取失败", task, done);
    }

    private <T> void load(String label, String errorTitle, Callable<T> task, java.util.function.Consumer<T> done) {
        if (busy) return;
        busy = true;
        LinearLayout curtain = Ui.column(this);
        curtain.setGravity(Gravity.CENTER);
        curtain.setClickable(true);
        curtain.setBackgroundColor(Palette.of(library).paper);
        curtain.addView(new ProgressBar(this), Ui.lp(this, 34, 34));
        Ui.space(curtain, 14);
        curtain.addView(Ui.text(this, label, 14, Palette.of(library).muted));
        root.addView(curtain);
        IO.execute(() -> {
            try {
                T result = task.call();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    root.removeView(curtain);
                    done.accept(result);
                    importIfReady();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    busy = false;
                    root.removeView(curtain);
                    String reason = error instanceof IOException && error.getMessage() != null
                            && error.getMessage().matches(".*[\\u4e00-\\u9fff].*")
                            ? error.getMessage() : "无法读取书籍，请检查文件格式、访问权限和可用空间。";
                    if (root.getChildCount() == 0) {
                        TextView retry = Ui.text(this, "重新打开书架", 17, Ui.ACCENT);
                        retry.setGravity(Gravity.CENTER);
                        retry.setOnClickListener(v -> showShelf());
                        root.addView(retry);
                    }
                    if (pendingImport != null) {
                        importIfReady();
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle(errorTitle).setMessage(reason)
                            .setPositiveButton("知道了", null).show();
                });
            }
        });
    }

    private void back() {
        if (busy) return;
        if (settings != null || search != null) {
            showShelf();
        } else if (reader != null) {
            if (!reader.back()) showShelf();
        } else if (shelf != null && shelf.back()) {
            shelfManaging = false;
        } else {
            finish();
        }
    }

    @Override public void onBackPressed() { back(); }
}
