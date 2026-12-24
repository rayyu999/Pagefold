package app.pagefold;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.util.List;

import static app.pagefold.Ui.*;

final class BookLibraries {
    private static final String KEY = "opds.libraries";
    private final MainActivity host;
    private final SharedPreferences prefs;
    private final Runnable changed;
    private final Palette colors;
    private final List<Opds> sources;
    private final LinearLayout content;

    static List<Opds> read(SharedPreferences prefs) {
        return Opds.decode(prefs.getString(KEY, "[]"));
    }

    BookLibraries(MainActivity host, Library library, Runnable changed) {
        this.host = host;
        this.changed = changed;
        prefs = library.prefs;
        sources = read(prefs);
        colors = Palette.of(library);
        content = column(host);
        pad(content, 20, 20, 20, 12);
        content.setBackgroundColor(colors.paper);
    }

    void show() {
        ScrollView scroll = new ScrollView(host);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(host).setView(scroll).create();
        render(dialog);
        dialog.show();
    }

    private TextView control(String label, Runnable click) {
        TextView view = text(host, label, 15, colors.dark ? colors.accent : 0xFFAC381F);
        view.setGravity(Gravity.CENTER);
        action(view, colors.bar, 10, click);
        return view;
    }

    private void save(AlertDialog dialog) {
        prefs.edit().putString(KEY, Opds.encode(sources)).apply();
        changed.run();
        render(dialog);
    }

    private void render(AlertDialog dialog) {
        content.removeAllViews();
        LinearLayout heading = row(host);
        heading.addView(title(host, "我的书库", 20, colors.ink), flex(host, 48));
        heading.addView(control("完成", dialog::dismiss), lp(host, 64, 44));
        content.addView(heading);
        space(content, 10);
        TextView intro = text(host, "添加免登录的 HTTPS OPDS 1.x 目录，或使用带 {searchTerms} 的搜索地址。仅添加信任的书库。搜索时，已启用的书库可能收到关键词。", 14, colors.muted);
        intro.setLineSpacing(dp(host, 4), 1);
        content.addView(intro);
        for (int i = 0; i < sources.size(); i++) {
            int index = i;
            Opds item = sources.get(i);
            space(content, 20);
            content.addView(text(host, item.name + (item.enabled ? "  ·  已启用" : "  ·  已停用"), 16, colors.ink));
            space(content, 4);
            content.addView(label(host, item.address, 12, colors.muted));
            space(content, 8);
            LinearLayout buttons = row(host);
            buttons.addView(control(item.enabled ? "停用" : "启用", () -> {
                sources.set(index, new Opds(item.name, item.address, !item.enabled));
                save(dialog);
            }), flex(host, 46));
            space(buttons, 6);
            buttons.addView(control("编辑", () -> edit(dialog, index)), flex(host, 46));
            space(buttons, 6);
            buttons.addView(control("移除", () -> new AlertDialog.Builder(host)
                    .setTitle("移除「" + item.name + "」？").setMessage("书架上的书、进度和折角会保留。")
                    .setNegativeButton("取消", null).setPositiveButton("移除", (v, which) -> {
                        sources.remove(index);
                        save(dialog);
                    }).show()), flex(host, 46));
            content.addView(buttons);
        }
        space(content, 20);
        if (sources.size() < Opds.MAX_SOURCES) {
            content.addView(control("添加书库", () -> edit(dialog, -1)), lp(host, MATCH, 48));
        } else {
            content.addView(text(host, "最多添加 " + Opds.MAX_SOURCES + " 个书库。", 13, colors.muted));
        }
    }

    private void edit(AlertDialog parent, int index) {
        Opds old = index < 0 ? null : sources.get(index);
        LinearLayout form = column(host);
        pad(form, 20, 12, 20, 0);
        EditText name = new EditText(host);
        name.setHint("书库名称");
        name.setSingleLine();
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        form.addView(name);
        EditText url = new EditText(host);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://example.org/opds");
        url.setSingleLine();
        form.addView(url);
        form.addView(text(host, "请勿填写密码或密钥。仅支持同站点的 EPUB 下载。", 13, Ui.MUTED));
        if (old != null) {
            name.setText(old.name);
            url.setText(old.address);
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(old == null ? "添加书库" : "编辑书库")
                .setView(scroll).setNegativeButton("取消", null).setPositiveButton("保存", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (name.getText().toString().trim().isEmpty()) {
                name.setError("请输入书库名称");
                return;
            }
            Opds source;
            try {
                source = new Opds(name.getText().toString(), url.getText().toString(), old == null || old.enabled);
            } catch (IllegalArgumentException invalid) {
                url.setError("请填写有效的 HTTPS 目录或搜索模板，去掉账号、密码和片段");
                return;
            }
            for (Opds other : sources) {
                if (other != old && other.address.equals(source.address)) {
                    url.setError("这个地址已添加");
                    return;
                }
            }
            if (old == null) sources.add(source);
            else sources.set(index, source);
            save(parent);
            dialog.dismiss();
        });
    }
}
