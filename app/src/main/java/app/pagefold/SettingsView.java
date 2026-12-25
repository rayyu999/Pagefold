package app.pagefold;

import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.net.SocketTimeoutException;
import java.util.concurrent.*;

import static app.pagefold.Ui.*;

final class SettingsView extends ScrollView {
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private final MainActivity host;
    private final Library library;
    private final ApkUpdate installer;
    private final LinearLayout content;
    private Palette colors;
    private boolean preview, busy, ready;
    private String status = "";
    private Releases.Entry latest;
    private UpdateClient client;
    private Future<?> pending;
    private boolean newer() { return latest != null && latest.newerThan(BuildConfig.VERSION_NAME); }

    SettingsView(MainActivity host, Library library) {
        super(host);
        this.host = host;
        this.library = library;
        installer = new ApkUpdate(host);
        preview = library.prefs.getBoolean("preview", Releases.isPreview(BuildConfig.VERSION_NAME));
        content = column(host);
        pad(content, 20, 10, 20, 24);
        addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        setVerticalScrollBarEnabled(false);
        render();
    }

    private void render() {
        int scroll = getScrollY();
        colors = Palette.of(library);
        host.paper(colors.paper, colors.dark);
        setBackgroundColor(colors.paper);
        content.removeAllViews();
        LinearLayout header = row(host);
        header.addView(button(host, R.drawable.g_prev, "返回书架", colors.ink, host::showShelf));
        header.addView(title(host, "设置", 23, colors.ink), flex(host, 52));
        content.addView(header);
        space(content, 12);
        LinearLayout brand = row(host);
        ImageView icon = new ImageView(host);
        icon.setImageResource(R.mipmap.ic_launcher);
        brand.addView(icon, lp(host, 62, 62));
        space(brand, 12);
        LinearLayout about = column(host);
        about.addView(title(host, "折角  Pagefold", 19, colors.ink));
        space(about, 5);
        about.addView(text(host, BuildConfig.VERSION_NAME
                + (Releases.isPreview(BuildConfig.VERSION_NAME) ? "  ·  预发布版" : "  ·  正式版"), 13, colors.muted));
        brand.addView(about, flex(host, WRAP));
        content.addView(brand);
        space(content, 24);
        section("应用更新");
        LinearLayout card = column(host);
        pad(card, 16, 14, 16, 12);
        card.setBackground(shape(host, colors.bar, 16));
        LinearLayout channels = row(host);
        channels.addView(text(host, "更新渠道", 14, colors.ink), flex(host, WRAP));
        channels.addView(channel("正式版", false), lp(host, 74, 44));
        channels.addView(channel("预发布版", true), lp(host, 82, 44));
        card.addView(channels);
        space(card, 10);
        String hint = preview ? "接收正式版和预发布版" : "只接收正式版，不会降级";
        TextView message = text(host, status.isEmpty() ? hint : status, 13, colors.muted);
        message.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setLineSpacing(dp(host, 3), 1);
        card.addView(message);
        space(card, 14);
        boolean download = newer() && latest.asset != null;
        if (download && !busy) {
            card.addView(primary(ready ? "立即安装" : "下载并安装", this::download));
            space(card, 6);
        }
        if (!download || busy) {
            TextView check = primary(busy ? "处理中…" : "检查更新", this::check);
            check.setEnabled(!busy);
            check.setAlpha(busy ? .58f : 1);
            card.addView(check);
        }
        LinearLayout links = row(host);
        if (download && !busy) links.addView(link("重新检查", this::check), flex(host, 44));
        links.addView(link("GitHub 发布页 ↗", this::releases), flex(host, 44));
        card.addView(links);
        content.addView(card);
        space(content, 22);
        section("阅读偏好");
        content.addView(new ReadingOptions(host, library, this::render));
        space(content, 17);
        TextView note = text(host, "搜书会查询中文维基文库、古登堡计划和已启用的书库。平台阅读将关键词发给微信读书。下载或检查更新时连接相应服务。书架和进度留在本机。", 12, colors.muted);
        note.setLineSpacing(dp(host, 4), 1);
        content.addView(note);
        if (scroll > 0) post(() -> scrollTo(0, scroll));
    }

    private void section(String name) {
        TextView title = text(host, name, 14, colors.muted);
        title.setTypeface(BOLD);
        title.setLetterSpacing(.08f);
        content.addView(title);
        space(content, 10);
    }

    private TextView channel(String label, boolean value) {
        TextView option = text(host, label, 13, preview == value ? colors.ink : colors.muted);
        option.setSelected(preview == value);
        option.setGravity(Gravity.CENTER);
        if (preview == value) option.setTypeface(BOLD);
        action(option, preview == value ? colors.paper : 0, 10, () -> {
            if (preview == value) return;
            cancel();
            preview = value;
            library.prefs.edit().putBoolean("preview", value).apply();
            latest = null;
            ready = false;
            status = "";
            render();
        });
        return option;
    }

    private TextView primary(String title, Runnable click) {
        TextView view = text(host, title, 15, colors.dark ? colors.paper : 0xFFFFFFFF);
        view.setTypeface(BOLD);
        view.setGravity(Gravity.CENTER);
        view.setLayoutParams(lp(host, MATCH, 48));
        action(view, colors.dark ? colors.accent : 0xFFB53922, 12, click);
        return view;
    }

    private TextView link(String label, Runnable click) {
        TextView view = text(host, label, 13, colors.muted);
        view.setGravity(Gravity.CENTER);
        action(view, 0, 8, click);
        return view;
    }

    private void releases() {
        String url = latest == null ? Releases.PAGE : latest.page();
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException e) {
            toast(host, "没有可用的浏览器");
        }
    }

    private void check() {
        if (busy) return;
        latest = null;
        ready = false;
        boolean selected = preview;
        runRequest(null, selected);
    }

    private void download() {
        if (!busy && newer() && latest.asset != null) runRequest(latest, preview);
    }

    private void runRequest(Releases.Entry target, boolean selected) {
        busy = true;
        UpdateClient request = new UpdateClient();
        client = request;
        status = target == null ? "正在检查更新…" : ready ? "正在校验安装包…" : "正在下载并校验安装包…";
        render();
        pending = NETWORK.submit(() -> {
            try {
                if (target == null) {
                    Releases.Entry result = request.check(selected);
                    complete(request, () -> {
                        latest = result;
                        if (result == null) status = selected ? "暂无可用的发布版本" : "暂未发布正式版";
                        else if (!newer()) status = "当前已是最新版本";
                        else status = "发现新版本 " + result.version + "\n" + (result.asset == null
                                ? "请前往 GitHub 发布页查看安装包。" : result.asset.name);
                    });
                } else {
                    File file = installer.prepare(target, request);
                    complete(request, () -> install(file));
                }
            } catch (Exception e) {
                complete(request, () -> {
                    ready = false;
                    if (e instanceof SocketTimeoutException) status = "网络请求超时，请重试。";
                    else if (e instanceof Releases.UnconfirmedPageException) {
                        status = "暂时无法核实版本，请重试或查看 GitHub 发布页。";
                    }
                    else status = target == null ? "检查更新失败，请检查网络后重试。"
                            : "下载或校验失败，请重试或查看 GitHub 发布页。";
                });
            }
        });
    }

    private void install(File file) {
        ready = true;
        status = "安装包已校验，等待安装。";
        if (!host.hasWindowFocus()) return;
        try {
            if (!ApkUpdate.launch(host, file)) status = "允许折角安装应用后，返回这里点击「立即安装」。";
        } catch (RuntimeException e) {
            status = "无法打开安装器，请重试或前往 GitHub 发布页。";
        }
    }

    private void complete(UpdateClient request, Runnable apply) {
        host.runOnUiThread(() -> {
            if (client != request || !isAttachedToWindow() || host.isFinishing() || host.isDestroyed()) return;
            busy = false;
            pending = null;
            client = null;
            apply.run();
            render();
        });
    }

    void cancel() {
        busy = false;
        UpdateClient old = client;
        client = null;
        if (pending != null) pending.cancel(true);
        if (old != null) old.cancel();
        pending = null;
    }

    @Override protected void onDetachedFromWindow() {
        cancel();
        super.onDetachedFromWindow();
    }
}
