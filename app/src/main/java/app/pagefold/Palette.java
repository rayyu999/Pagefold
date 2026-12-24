package app.pagefold;

final class Palette {
    static final Palette[] ALL = {
        new Palette(Ui.PAPER, Ui.INK, Ui.MUTED, Ui.LINE, Ui.CREAM, 0xFFE6DECB, 0xFFFCF9F1, false),
        new Palette(0xFFDCE4CF, 0xFF27301F, 0xFF5F6B55, 0xFFC3CDB4, 0xFFCFD9C0, 0xFFC9D4B9, 0xFFF1F5E9, false),
        new Palette(0xFF171614, 0xFFC2BBAD, 0xFFA49D92, 0xFF36332F, 0xFF22201D, 0xFF0F0E0D, 0xFF3A3631, true)
    };
    final int paper, ink, muted, line, bar, behind, flap, accent;
    final boolean dark;

    private Palette(int paper, int ink, int muted, int line, int bar, int behind, int flap, boolean dark) {
        this.paper = paper;
        this.ink = ink;
        this.muted = muted;
        this.line = line;
        this.bar = bar;
        this.behind = behind;
        this.flap = flap;
        this.dark = dark;
        this.accent = dark ? 0xFFE2674A : Ui.ACCENT;
    }

    static Palette of(Library library) { return ALL[library.prefs.getInt("theme", 0)]; }
}
