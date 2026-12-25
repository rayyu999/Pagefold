package app.pagefold;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Book {
    static final int MAX_CHAPTERS = 16000;
    static final int MAX_CHARS = 8 * 1024 * 1024;
    private static final int VERSION = 1;
    final String id, title, author, text;
    final List<Chapter> chapters;
    final int length;
    final byte[] cover;

    static final class Chapter {
        final String title;
        final int start;

        Chapter(String title, int start) {
            this.title = shortLabel(title);
            this.start = start;
        }
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters) {
        this(id, title, author, text, chapters, text.length(), null);
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters, byte[] cover) {
        this(id, title, author, text, chapters, text.length(), cover);
    }

    private Book(String id, String title, String author, String text, List<Chapter> chapters, int length, byte[] cover) {
        this.id = id;
        this.title = shortLabel(title);
        this.author = shortLabel(author);
        this.text = text;
        this.chapters = chapters;
        this.length = length;
        this.cover = cover;
    }

    static boolean isSample(String id) {
        return id != null && id.startsWith("sample-");
    }

    boolean isSample() {
        return isSample(id);
    }

    private static String shortLabel(String s) {
        String label = s.replace('\n', ' ').replace('\r', ' ').trim();
        return label.length() > 160 ? label.substring(0, 159) + "…" : label;
    }

    int chapterAt(int offset) {
        int lo = 0, hi = chapters.size();
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (chapters.get(mid).start <= offset) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    // Keep layout work bounded even for a novel with no chapter headings.
    int[] blocks() {
        ArrayList<Integer> points = new ArrayList<>();
        for (int i = 0; i < chapters.size(); i++) {
            int end = i + 1 < chapters.size() ? chapters.get(i + 1).start : length;
            int start = chapters.get(i).start;
            points.add(start);
            while (end - start > 8192) {
                int cut = start + 8192;
                for (int k = cut; k > start + 6144; k--) {
                    if (text.charAt(k - 1) == '\n') { cut = k; break; }
                }
                if (Character.isLowSurrogate(text.charAt(cut))) cut--;
                start = cut;
                points.add(start);
            }
        }
        points.add(length);
        int[] result = new int[points.size()];
        for (int i = 0; i < result.length; i++) result[i] = points.get(i);
        return result;
    }

    void write(OutputStream output) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(output));
        out.writeInt(VERSION);
        out.writeUTF(title);
        out.writeUTF(author);
        out.writeInt(length);
        out.writeInt(chapters.size());
        for (Chapter chapter : chapters) {
            out.writeUTF(chapter.title);
            out.writeInt(chapter.start);
        }
        Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(text);
        writer.flush();
    }

    static Book read(String id, InputStream input, boolean full) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(input));
        if (in.readInt() != VERSION) throw new IOException("书籍保存格式不兼容");
        String title = in.readUTF(), author = in.readUTF();
        int length = in.readInt();
        if (length < 1 || length > MAX_CHARS) throw new IOException("书籍长度异常");
        if (!full) return new Book(id, title, author, null, Collections.emptyList(), length, null);
        int count = in.readInt();
        if (count < 1 || count > MAX_CHAPTERS) throw new IOException("目录数据异常");
        List<Chapter> chapters = new ArrayList<>(count);
        int last = -1;
        for (int i = 0; i < count; i++) {
            Chapter chapter = new Chapter(in.readUTF(), in.readInt());
            if (chapter.start <= last || chapter.start >= length || i == 0 && chapter.start != 0) {
                throw new IOException("章节位置异常");
            }
            last = chapter.start;
            chapters.add(chapter);
        }
        Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        char[] text = new char[length];
        int n = 0;
        while (n < length) {
            int read = reader.read(text, n, length - n);
            if (read < 0) throw new EOFException("正文不完整");
            n += read;
        }
        return new Book(id, title, author, new String(text), chapters);
    }
}
