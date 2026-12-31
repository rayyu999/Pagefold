package app.pagefold;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import static app.pagefold.Ui.*;

/** Both settings surfaces use the same preference keys and controls. */
final class ReadingOptions extends LinearLayout {
    private final MainActivity host;
    private final Library library;
    private final Palette colors;
    private final Runnable refresh;
    private int fontSize, spacing, font, theme;

    ReadingOptions(MainActivity host, Library library, Runnable refresh) {
        super(host);
        this.host = host;
        this.library = library;
        this.refresh = refresh;
        setOrientation(VERTICAL);
        fontSize = library.prefs.getInt("size", 19);
        spacing = library.prefs.getInt("spacing", 1);
        font = library.prefs.getInt("font", 0);
        theme = library.prefs.getInt("theme", 0);
        colors = Palette.ALL[theme];
        LinearLayout size = setting(this, "字号");
        size.addView(step(-1), lp(host, 48, 44));
        TextView value = text(host, Integer.toString(fontSize), 15, colors.ink);
        value.setGravity(Gravity.CENTER);
        size.addView(value, lp(host, 52, 48));
        size.addView(step(1), lp(host, 48, 44));
        choices(setting(this, "行距"), new String[]{"紧凑", "标准", "宽松"}, spacing, i -> spacing = i, null);
        choices(setting(this, "字体"), new String[]{"宋体", "黑体"}, font, i -> font = i,
                new Typeface[]{serif(host), Typeface.SANS_SERIF});
        LinearLayout themes = setting(this, "纸张");
        String[] names = {"纸", "苔", "夜"};
        for (int i = 0; i < 3; i++) {
            int choice = i;
            Palette t = Palette.ALL[i];
            TextView swatch = text(host, names[i], 14, t.ink);
            swatch.setGravity(Gravity.CENTER);
            GradientDrawable shape = shape(host, t.paper, 24);
            shape.setStroke(dp(host, theme == i ? 2 : 1), theme == i ? colors.accent : colors.line);
            swatch.setBackground(shape);
            swatch.setSelected(theme == i);
            swatch.setOnClickListener(v -> { theme = choice; changeStyle(); });
            space(themes, 10);
            themes.addView(swatch, lp(host, 44, 44));
        }
    }

    private LinearLayout setting(LinearLayout parent, String name) {
        LinearLayout line = row(host);
        line.addView(text(host, name, 14, colors.muted), flex(host, WRAP));
        parent.addView(line, lp(host, MATCH, 56));
        return line;
    }

    private View step(int direction) {
        TextView button = text(host, direction < 0 ? "A−" : "A+", 16, colors.ink);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(direction < 0 ? "减小字号" : "增大字号");
        action(button, colors.bar, 10, () -> { fontSize += direction; changeStyle(); });
        button.setEnabled(fontSize + direction >= 16 && fontSize + direction <= 24);
        button.setAlpha(button.isEnabled() ? 1 : .38f);
        return button;
    }

    private void choices(LinearLayout parent, String[] names, int selected, IntConsumer update, Typeface[] faces) {
        LinearLayout group = row(host);
        group.setBackground(shape(host, colors.bar, 12));
        pad(group, 3, 3, 3, 3);
        for (int i = 0; i < names.length; i++) {
            int choice = i;
            TextView option = text(host, names[i], 13, selected == i ? colors.ink : colors.muted);
            if (faces != null && i < faces.length && faces[i] != null) option.setTypeface(faces[i]);
            option.setGravity(Gravity.CENTER);
            option.setSelected(selected == i);
            action(option, selected == i ? colors.paper : 0, 9, () -> { update.accept(choice); changeStyle(); });
            group.addView(option, lp(host, 58, 40));
        }
        parent.addView(group);
    }

    private void changeStyle() {
        library.prefs.edit().putInt("size", fontSize).putInt("spacing", spacing)
                .putInt("font", font).putInt("theme", theme).apply();
        refresh.run();
    }
}
