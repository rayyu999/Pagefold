package app.pagefold;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class Book {
    static final int MAX_CHAPTERS = 16000;
    static final int MAX_IMAGES = 512;
    static final int MAX_SUBHEADINGS = 16000;
    static final int MAX_CHARS = 8 * 1024 * 1024;
    static final char IMAGE_MARK = '\uFFFC';
    private static final int[] EMPTY_INTS = new int[0];
    private static final int VERSION = 4;
    private static final Pattern PART_LEVEL = Pattern.compile(
            "(?i)^(?:第[〇零一二三四五六七八九十百千万两兩0-9０-９]+(?:部分|部|卷|篇|册|冊|编|編|辑|輯)"
            + "|卷[〇零一二三四五六七八九十百千万两兩上中下0-9０-９]+"
            + "|[上中下][卷篇部册冊]"
            + "|(?:part|book|volume)\\h+(?:[0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve))"
            + "(?:$|[ \\t　·•、.：:—–-].*)");
    private static final Pattern CHAPTER_LEVEL = Pattern.compile(
            "(?i)^(?:第[〇零一二三四五六七八九十百千万两兩0-9０-９]+[章回讲講话話幕]"
            + "|chapter\\h+(?:[0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve))"
            + "(?:$|[ \\t　·•、.：:—–-].*)");
    private static final Pattern SECTION_LEVEL = Pattern.compile(
            "(?i)^(?:第[〇零一二三四五六七八九十百千万两兩0-9０-９]+[节節]"
            + "|section\\h+(?:[0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve))"
            + "(?:$|[ \\t　·•、.：:—–-].*)");
    private static final Pattern FRONT_BACK_LEVEL = Pattern.compile(
            "(?i)^(?:(?:自|总|總|译者|譯者|作者|推荐|推薦|再版|新版|修订版|修訂版|中文版|原版|英文版|代|小|前|千禧版)?序(?:言|章)?"
            + "|前言|引言|导言|導言|导读|導讀|导论|導論|绪论|緒論|楔子|引子|致谢|致謝|尾声|尾聲|结语|結語|结束语|結束語|后记|後記|终章|終章|跋|附录|附錄|番外|开篇|目錄|目录"
            + "|prologue|epilogue|preface|foreword|introduction|acknowledg(?:e)?ments|appendix)"
            + "(?:$|[ \\t　·•、.：:—–-].*)");
    final String id, title, author, text;
    final List<Chapter> chapters;
    final List<Image> images;
    final int[] subheadings;
    final int length;
    final byte[] cover;

    static final class Image {
        final String name;
        final int offset;
        final int width;
        final int height;
        final byte[] bytes;

        Image(String name, int offset, int width, int height, byte[] bytes) {
            this.name = name;
            this.offset = offset;
            this.width = Math.max(1, width);
            this.height = Math.max(1, height);
            this.bytes = bytes;
        }
    }

    static final class Chapter {
        final String title;
        final int start;
        final int level;

        Chapter(String title, int start) {
            this(title, start, 0);
        }

        Chapter(String title, int start, int level) {
            this.title = shortLabel(title);
            this.start = start;
            this.level = Math.max(0, Math.min(3, level));
        }
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters) {
        this(id, title, author, text, chapters, Collections.emptyList(), EMPTY_INTS, text.length(), null);
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters, byte[] cover) {
        this(id, title, author, text, chapters, Collections.emptyList(), EMPTY_INTS, text.length(), cover);
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters, List<Image> images, byte[] cover) {
        this(id, title, author, text, chapters, images, EMPTY_INTS, text.length(), cover);
    }

    Book(String id, String title, String author, String text, List<Chapter> chapters,
         List<Image> images, int[] subheadings, byte[] cover) {
        this(id, title, author, text, chapters, images, subheadings, text.length(), cover);
    }

    private Book(String id, String title, String author, String text, List<Chapter> chapters,
                 List<Image> images, int[] subheadings, int length, byte[] cover) {
        this.id = id;
        this.title = shortLabel(title);
        this.author = shortLabel(author);
        this.text = text;
        this.chapters = chapters;
        this.images = images == null ? Collections.emptyList() : images;
        this.subheadings = subheadings == null ? EMPTY_INTS : subheadings;
        this.length = length;
        this.cover = cover;
    }

    boolean isSubheadingAt(int offset) {
        return subheadings.length > 0 && Arrays.binarySearch(subheadings, offset) >= 0;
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

    static int[] displayLevels(List<Chapter> chapters) {
        if (chapters == null || chapters.isEmpty()) return new int[0];
        int n = chapters.size();
        int[] result = new int[n];
        int minExplicit = Integer.MAX_VALUE, maxExplicit = 0;
        for (Chapter ch : chapters) {
            if (ch.level < minExplicit) minExplicit = ch.level;
            if (ch.level > maxExplicit) maxExplicit = ch.level;
        }
        if (maxExplicit > 0) {
            for (int i = 0; i < n; i++) {
                result[i] = Math.min(2, Math.max(0, chapters.get(i).level - minExplicit));
            }
            return result;
        }
        boolean hasPart = false, hasChapter = false, hasSection = false;
        for (Chapter ch : chapters) {
            String t = ch.title.trim();
            if (PART_LEVEL.matcher(t).matches()) hasPart = true;
            else if (CHAPTER_LEVEL.matcher(t).matches()) hasChapter = true;
            else if (SECTION_LEVEL.matcher(t).matches()) hasSection = true;
        }
        if (hasPart && hasChapter) {
            boolean inChapter = false;
            for (int i = 0; i < n; i++) {
                String t = chapters.get(i).title.trim();
                if (PART_LEVEL.matcher(t).matches() || FRONT_BACK_LEVEL.matcher(t).matches()) {
                    result[i] = 0;
                    inChapter = false;
                } else if (CHAPTER_LEVEL.matcher(t).matches()) {
                    result[i] = 1;
                    inChapter = true;
                } else if (SECTION_LEVEL.matcher(t).matches()) {
                    result[i] = 2;
                } else {
                    result[i] = inChapter ? 2 : 0;
                }
            }
        } else if (hasChapter && hasSection) {
            for (int i = 0; i < n; i++) {
                String t = chapters.get(i).title.trim();
                result[i] = SECTION_LEVEL.matcher(t).matches() ? 1 : 0;
            }
        }
        return result;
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
            out.writeByte(chapter.level);
        }
        out.writeInt(images.size());
        for (Image img : images) {
            out.writeUTF(img.name);
            out.writeInt(img.offset);
            out.writeInt(img.width);
            out.writeInt(img.height);
        }
        out.writeInt(subheadings.length);
        for (int off : subheadings) out.writeInt(off);
        Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(text);
        writer.flush();
    }

    static Book read(String id, InputStream input, boolean full) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(input));
        int version = in.readInt();
        if (version < 1 || version > VERSION) throw new IOException("书籍保存格式不兼容");
        String title = in.readUTF(), author = in.readUTF();
        int length = in.readInt();
        if (length < 1 || length > MAX_CHARS) throw new IOException("书籍长度异常");
        if (!full) return new Book(id, title, author, null, Collections.emptyList(), Collections.emptyList(), EMPTY_INTS, length, null);
        int count = in.readInt();
        if (count < 1 || count > MAX_CHAPTERS) throw new IOException("目录数据异常");
        List<Chapter> chapters = new ArrayList<>(count);
        int last = -1;
        for (int i = 0; i < count; i++) {
            String chTitle = in.readUTF();
            int chStart = in.readInt();
            int chLevel = version >= 2 ? in.readByte() : 0;
            Chapter chapter = new Chapter(chTitle, chStart, chLevel);
            if (chapter.start <= last || chapter.start >= length || i == 0 && chapter.start != 0) {
                throw new IOException("章节位置异常");
            }
            last = chapter.start;
            chapters.add(chapter);
        }
        List<Image> images = Collections.emptyList();
        if (version >= 3) {
            int imgCount = in.readInt();
            if (imgCount < 0 || imgCount > MAX_IMAGES) throw new IOException("插图数据异常");
            if (imgCount > 0) {
                images = new ArrayList<>(imgCount);
                for (int i = 0; i < imgCount; i++) {
                    String name = in.readUTF();
                    int offset = in.readInt();
                    int width = in.readInt();
                    int height = in.readInt();
                    if (!name.matches("[A-Za-z0-9._-]+") || offset < 0 || offset >= length || width < 1 || height < 1) {
                        throw new IOException("插图索引异常");
                    }
                    images.add(new Image(name, offset, width, height, null));
                }
            }
        }
        int[] subheadings = EMPTY_INTS;
        if (version >= 4) {
            int subCount = in.readInt();
            if (subCount < 0 || subCount > MAX_SUBHEADINGS) throw new IOException("小标题数据异常");
            if (subCount > 0) {
                subheadings = new int[subCount];
                int prevSub = -1;
                for (int i = 0; i < subCount; i++) {
                    int off = in.readInt();
                    if (off <= prevSub || off >= length) throw new IOException("小标题位置异常");
                    subheadings[i] = off;
                    prevSub = off;
                }
            }
        }
        Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        char[] text = new char[length];
        int n = 0;
        while (n < length) {
            int read = reader.read(text, n, length - n);
            if (read < 0) throw new EOFException("正文不完整");
            n += read;
        }
        return new Book(id, title, author, new String(text), chapters, images, subheadings, null);
    }
}
