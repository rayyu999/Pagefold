package app.pagefold;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import java.io.*;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

final class BookImporter {
    static final int MIB = 1024 * 1024;
    private static final Pattern HEADING = Pattern.compile(
            "(?im)^[ \\t　]*("
            + "第[〇零一二三四五六七八九十百千万两兩0-9０-９]+(?:部分|[章回节節卷部篇集讲講话話幕辑輯])"
            + "(?:$|[ \\t　·•、.：:—–-][^。；\\r\\n]{0,64}(?<![。；，])|[^。；，\\r\\n]{0,65}(?<![。；，]))"
            + "|卷[〇零一二三四五六七八九十百千万两兩上中下0-9０-９]+(?:$|[ \\t　·•、.：:—–-][^。！？；，\\r\\n]{0,50})"
            + "|[上中下][卷篇部册冊](?:$|[ \\t　·•、.：:—–-][^。！？；，\\r\\n]{0,40})"
            + "|(?:chapter|part|book|section)\\h+(?:[0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?:$|[:.\\h—–-][^\\r\\n]{0,60})"
            + "|(?:(?:自|总|總|译者|譯者|作者|推荐|推薦|再版|新版|修订版|修訂版|中文版|原版|英文版|代|小|前)?序(?:言|章)?"
            + "|前言|引言|导言|導言|导读|導讀|导论|導論|绪论|緒論|楔子|引子|致谢|致謝|尾声|尾聲|结语|結語|结束语|結束語|后记|後記|终章|終章|跋|附录|附錄)"
            + "(?:$|[ \\t　：:—–-][^。！？；，\\r\\n]{0,35})"
            + "|番外(?:[ \\t　：:—–-][^\\r\\n]{0,40})?"
            + "|(?:prologue|epilogue|preface|foreword|introduction|acknowledg(?:e)?ments|appendix)(?:$|[ \\t:：—–-][^\\r\\n]{0,40})"
            + ")[ \\t　]*$");
    private static final Pattern CLASSICAL_HEADING = Pattern.compile(
            "(?m)^[ \\t　]*([\\u4e00-\\u9fff]{1,10}第[〇零一二三四五六七八九十百]+)[ \\t　]*$");
    private static final Pattern PLACEHOLDER_TITLE = Pattern.compile("^第\\s*\\d+\\s*节$");
    private static final Pattern TITLE_NOISE = Pattern.compile("[\\s　《》·•・:：\\-—–_.,!?()（）【】\\[\\]]+");

    static Book read(File file, String name) throws IOException {
        return read(file, name, false);
    }

    static Book readDownload(File file, String title) throws IOException {
        return read(file, title + ".epub", true);
    }

    static Book readTextDownload(File file, String title, String author) throws IOException {
        if (file.length() > 8L * MIB) throw new IOException("TXT 文件不能超过 8 MiB");
        String id = contentId(file);
        String safeTitle = title == null ? "" : title.trim();
        if (safeTitle.isEmpty()) safeTitle = "未命名的书";
        String safeAuthor = author == null ? "" : author.trim();
        return plain(id, safeTitle, safeAuthor, decode(Files.readAllBytes(file.toPath())));
    }

    private static Book read(File file, String name, boolean downloaded) throws IOException {
        String lower = name.toLowerCase(Locale.ROOT);
        boolean epub = lower.endsWith(".epub");
        if (!epub && !lower.endsWith(".txt")) throw new IOException("请选择 TXT 或 EPUB 文件");
        if (file.length() > (epub ? 32L : 8L) * MIB) throw new IOException(
                epub ? "EPUB 文件不能超过 32 MiB" : "TXT 文件不能超过 8 MiB");
        String id = contentId(file);
        String title = name.substring(0, name.lastIndexOf('.')).trim();
        if (title.isEmpty()) title = "未命名的书";
        if (!epub) return plain(id, title, "", decode(Files.readAllBytes(file.toPath())));
        try (ZipFile zip = new ZipFile(file)) {
            if (downloaded) verifyEpubType(zip);
            return new Archive(zip).parse(id, title);
        } catch (ZipException | IllegalArgumentException e) {
            throw new IOException("EPUB 文件已损坏或已加密", e);
        }
    }

    private static void verifyEpubType(ZipFile zip) throws IOException {
        byte[] expected = "application/epub+zip".getBytes(StandardCharsets.US_ASCII);
        ZipEntry entry = zip.getEntry("mimetype");
        if (entry != null && entry.getSize() == expected.length) {
            try (DataInputStream in = new DataInputStream(zip.getInputStream(entry))) {
                byte[] actual = new byte[expected.length];
                in.readFully(actual);
                if (in.read() == -1 && Arrays.equals(actual, expected)) return;
            }
        }
        throw new IOException("书源未返回有效的 EPUB 文件");
    }

    private static final class RawMatch {
        final int start, end;
        final String title;
        RawMatch(int start, int end, String title) {
            this.start = start;
            this.end = end;
            this.title = title;
        }
    }

    private static String normalizeTitle(String s) {
        if (s == null) return "";
        return TITLE_NOISE.matcher(s).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static boolean sameTitle(String a, String b) {
        String na = normalizeTitle(a), nb = normalizeTitle(b);
        return !na.isEmpty() && na.equals(nb);
    }

    private static boolean hasDensePrefixChapters(List<Book.Chapter> chapters, String text) {
        if (chapters == null || text == null || chapters.size() < 6 || text.length() < 8000) return false;
        int tiny = 0, limit = Math.min(chapters.size() - 1, 15);
        for (int i = 0; i < limit; i++) {
            if (chapters.get(i + 1).start - chapters.get(i).start < 200) tiny++;
        }
        return tiny >= 5;
    }

    static boolean isHeadingLine(String line) {
        if (line == null) return false;
        String s = line.trim();
        if (s.isEmpty() || s.length() > 80) return false;
        return HEADING.matcher(s).matches() || CLASSICAL_HEADING.matcher(s).matches();
    }

    static boolean needsChapterRepair(Book book) {
        if (book == null) return false;
        return book.chapters.size() == 1
                || hasDegenerateChapters(book.chapters, book.title)
                || hasDensePrefixChapters(book.chapters, book.text);
    }

    static boolean hasDegenerateChapters(List<Book.Chapter> chapters, String bookTitle) {
        if (chapters == null || chapters.size() < 2) return false;
        String normBook = normalizeTitle(bookTitle);
        Map<String, Integer> counts = new HashMap<>();
        int maxCount = 0, generic = 0;
        for (Book.Chapter ch : chapters) {
            String raw = ch.title == null ? "" : ch.title.trim();
            String norm = normalizeTitle(raw);
            if (norm.isEmpty() || PLACEHOLDER_TITLE.matcher(raw).matches()
                    || (!normBook.isEmpty() && norm.equals(normBook))) {
                generic++;
            }
            int c = counts.getOrDefault(norm, 0) + 1;
            counts.put(norm, c);
            if (c > maxCount) maxCount = c;
        }
        return (maxCount >= 2 && maxCount * 5 >= chapters.size() * 3)
                || (generic >= 2 && generic * 2 >= chapters.size());
    }

    private static int distinctTitleCount(List<Book.Chapter> chapters) {
        Set<String> seen = new HashSet<>();
        for (Book.Chapter ch : chapters) seen.add(normalizeTitle(ch.title));
        return seen.size();
    }

    private static String firstNonEmptyLine(String text, int start, int limit) {
        int i = start;
        while (i < limit && Character.isWhitespace(text.charAt(i))) i++;
        if (i >= limit) return "";
        int end = text.indexOf('\n', i);
        if (end < 0 || end > limit) end = limit;
        return text.substring(i, end).trim();
    }

    private static String extractFirstHeading(String prose, String bookTitle) {
        int pos = 0, len = prose.length();
        for (int line = 0; line < 2 && pos < len; line++) {
            while (pos < len && Character.isWhitespace(prose.charAt(pos))) pos++;
            if (pos >= len) break;
            int nl = prose.indexOf('\n', pos);
            int end = nl < 0 ? len : nl;
            String text = prose.substring(pos, end).trim();
            if (text.length() <= 80 && HEADING.matcher(text).matches()) return text;
            if (!sameTitle(text, bookTitle)) break;
            pos = end + 1;
        }
        return "";
    }

    private static boolean looksLikeShortTitle(String line, String bookTitle) {
        if (line.length() < 2 || line.length() > 45 || sameTitle(line, bookTitle)) return false;
        char last = line.charAt(line.length() - 1);
        return "。！？；，、,.!?;:：\"”’".indexOf(last) < 0;
    }

    private static String extractShortFirstLine(String text, int start, int limit, String bookTitle) {
        int i = start;
        while (i < limit && Character.isWhitespace(text.charAt(i))) i++;
        if (i >= limit) return "";
        int nl = text.indexOf('\n', i);
        if (nl < 0 || nl >= limit) return "";
        String first = text.substring(i, nl).trim();
        if (!looksLikeShortTitle(first, bookTitle)) return "";
        int rest = nl + 1;
        while (rest < limit && Character.isWhitespace(text.charAt(rest))) rest++;
        return rest < limit ? first : "";
    }

    static List<Book.Chapter> repairChapters(String text, String title, List<Book.Chapter> current) {
        if (text == null || text.isEmpty()) return null;
        List<Book.Chapter> detected = detectChapters(text, title);
        if (detected.size() >= 2 && !hasDegenerateChapters(detected, title)) {
            return detected;
        }
        if (current == null || current.size() < 2) return null;
        String normBook = normalizeTitle(title);
        Map<String, Integer> counts = new HashMap<>();
        String dominant = "";
        int maxCount = 0;
        for (Book.Chapter ch : current) {
            String norm = normalizeTitle(ch.title);
            int c = counts.getOrDefault(norm, 0) + 1;
            counts.put(norm, c);
            if (c > maxCount) { maxCount = c; dominant = norm; }
        }
        List<Book.Chapter> relabeled = new ArrayList<>(current.size());
        for (int i = 0; i < current.size(); i++) {
            Book.Chapter ch = current.get(i);
            int nextStart = i + 1 < current.size() ? current.get(i + 1).start : text.length();
            String norm = normalizeTitle(ch.title);
            boolean replaceable = norm.isEmpty() || PLACEHOLDER_TITLE.matcher(ch.title).matches()
                    || (!normBook.isEmpty() && norm.equals(normBook))
                    || (maxCount >= 2 && maxCount * 2 >= current.size() && norm.equals(dominant));
            String label = ch.title;
            if (replaceable) {
                String candidate = extractShortFirstLine(text, ch.start, nextStart, title);
                if (!candidate.isEmpty()) label = candidate;
            }
            relabeled.add(new Book.Chapter(label, ch.start));
        }
        if (distinctTitleCount(relabeled) > distinctTitleCount(current)
                && !hasDegenerateChapters(relabeled, title)) {
            return relabeled;
        }
        return null;
    }

    static List<Book.Chapter> detectChapters(String text, String title) {
        List<Book.Chapter> chapters = matchChapters(HEADING, text, 1);
        if (chapters.size() < 2) {
            List<Book.Chapter> classical = matchChapters(CLASSICAL_HEADING, text, 2);
            if (!classical.isEmpty()) chapters = classical;
        }
        if (chapters.isEmpty()) chapters.add(new Book.Chapter(title, 0));
        return chapters;
    }

    private static boolean hasBodyBetween(String text, int from, int to) {
        int nonWs = 0, lines = 0;
        boolean inLine = false;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                inLine = false;
            } else if (!Character.isWhitespace(c)) {
                nonWs++;
                if (!inLine) { inLine = true; lines++; }
            }
        }
        return nonWs >= 40 || (nonWs > 0 && lines == 1 && hasSentenceEnd(text, from, to));
    }

    private static boolean hasSentenceEnd(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            if ("。！？.!?;；".indexOf(text.charAt(i)) >= 0) return true;
        }
        return false;
    }

    private static List<Book.Chapter> matchChapters(Pattern pattern, String text, int minMatches) {
        Matcher matcher = pattern.matcher(text);
        List<RawMatch> raw = new ArrayList<>();
        int lastStart = -1;
        while (matcher.find() && raw.size() < Book.MAX_CHAPTERS) {
            int start = matcher.start(1);
            if (start <= lastStart) continue;
            raw.add(new RawMatch(start, matcher.end(), matcher.group(1)));
            lastStart = start;
        }
        if (raw.size() < minMatches) return new ArrayList<>();
        boolean[] hasBody = new boolean[raw.size()];
        boolean[] hasProseSentence = new boolean[raw.size()];
        for (int i = 0; i < raw.size(); i++) {
            int next = i + 1 < raw.size() ? raw.get(i + 1).start : text.length();
            hasBody[i] = hasBodyBetween(text, raw.get(i).end, next);
            hasProseSentence[i] = hasSentenceEnd(text, raw.get(i).end, next);
        }
        boolean[] skip = new boolean[raw.size()];
        int idx = 0;
        while (idx < raw.size()) {
            if (hasBody[idx]) { idx++; continue; }
            int j = idx;
            while (j < raw.size() && !hasBody[j]) j++;
            if (j - idx >= 3) {
                for (int k = idx; k < j; k++) skip[k] = true;
                // Also skip the final entry of a contiguous TOC block if its title repeats later.
                if (j < raw.size()) {
                    String tailNorm = normalizeTitle(raw.get(j).title);
                    for (int m = j + 1; m < raw.size(); m++) {
                        if (tailNorm.equals(normalizeTitle(raw.get(m).title))) {
                            skip[j] = true;
                            break;
                        }
                    }
                }
            }
            idx = j;
        }
        for (int i = 0; i < raw.size(); i++) {
            if (skip[i] || hasProseSentence[i]) continue;
            String norm = normalizeTitle(raw.get(i).title);
            if (norm.isEmpty()) continue;
            for (int m = 0; m < raw.size(); m++) {
                if (m != i && hasProseSentence[m] && norm.equals(normalizeTitle(raw.get(m).title))) {
                    skip[i] = true;
                    break;
                }
            }
        }
        List<Book.Chapter> chapters = new ArrayList<>();
        int matched = 0;
        for (int i = 0; i < raw.size() && chapters.size() < Book.MAX_CHAPTERS; i++) {
            if (skip[i]) continue;
            RawMatch m = raw.get(i);
            if (chapters.isEmpty() && m.start > 0) {
                chapters.add(new Book.Chapter("开篇", 0));
                if (chapters.size() >= Book.MAX_CHAPTERS) break;
            }
            chapters.add(new Book.Chapter(m.title, m.start));
            matched++;
        }
        return matched >= minMatches ? chapters : new ArrayList<>();
    }

    static Book plain(String id, String title, String author, String content) throws IOException {
        String text = content.replace("\r\n", "\n").replace('\r', '\n')
                .replace("\ufeff", "").trim();
        if (text.isEmpty() || text.matches("(?s)[\\s　]*") || text.indexOf('\0') >= 0) {
            throw new IOException("没有找到可阅读的文字");
        }
        return new Book(id, title, author, text, detectChapters(text, title));
    }

    private static String contentId(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) >= 0;) digest.update(buffer, 0, n);
            }
            StringBuilder result = new StringBuilder();
            for (byte b : digest.digest()) result.append(Integer.toHexString(256 + (b & 255)).substring(1));
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("无法识别文件", e);
        }
    }

    private static String decode(byte[] data) throws IOException {
        Charset encoding = StandardCharsets.UTF_8;
        boolean utf16Bom = data.length >= 2 && (data[0] == -1 && data[1] == -2 || data[0] == -2 && data[1] == -1);
        boolean utf8Bom = data.length >= 3 && data[0] == -17 && data[1] == -69 && data[2] == -65;
        if (utf16Bom) encoding = StandardCharsets.UTF_16;
        try {
            return encoding.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException invalid) {
            if (!utf16Bom && !utf8Bom) {
                try {
                    return Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(data)).toString();
                } catch (CharacterCodingException | UnsupportedCharsetException ignored) { }
            }
            throw new IOException("无法识别文字编码，请将文件另存为 UTF-8");
        }
    }

    static boolean looksLikeImage(byte[] data) {
        if (data == null || data.length < 12) return false;
        int b0 = data[0] & 0xFF, b1 = data[1] & 0xFF, b2 = data[2] & 0xFF, b3 = data[3] & 0xFF;
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true;
        if (b0 == 0x89 && b1 == 'P' && b2 == 'N' && b3 == 'G'
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) return true;
        if (b0 == 'G' && b1 == 'I' && b2 == 'F' && b3 == '8'
                && (data[4] == '7' || data[4] == '9') && data[5] == 'a') return true;
        return b0 == 'R' && b1 == 'I' && b2 == 'F' && b3 == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
    }

    static String imageExtension(byte[] data) {
        if (data == null || data.length < 12) return ".bin";
        int b0 = data[0] & 0xFF, b1 = data[1] & 0xFF;
        if (b0 == 0xFF && b1 == 0xD8) return ".jpg";
        if (b0 == 0x89 && b1 == 'P') return ".png";
        if (b0 == 'G' && b1 == 'I') return ".gif";
        if (b0 == 'R' && b1 == 'I') return ".webp";
        return ".bin";
    }

    static int[] imageSize(byte[] data) {
        if (!looksLikeImage(data)) return null;
        int b0 = data[0] & 0xFF, b1 = data[1] & 0xFF;
        if (b0 == 0x89 && b1 == 'P' && data.length >= 24) {
            int w = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16)
                    | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
            int h = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16)
                    | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
            return w > 0 && h > 0 ? new int[]{w, h} : null;
        }
        if (b0 == 'G' && b1 == 'I' && data.length >= 10) {
            int w = (data[6] & 0xFF) | ((data[7] & 0xFF) << 8);
            int h = (data[8] & 0xFF) | ((data[9] & 0xFF) << 8);
            return w > 0 && h > 0 ? new int[]{w, h} : null;
        }
        if (b0 == 0xFF && b1 == 0xD8) {
            int i = 2;
            while (i + 3 < data.length) {
                while (i < data.length && (data[i] & 0xFF) != 0xFF) i++;
                while (i < data.length && (data[i] & 0xFF) == 0xFF) i++;
                if (i >= data.length) break;
                int marker = data[i++] & 0xFF;
                if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) continue;
                if (i + 1 >= data.length) break;
                int segLen = ((data[i] & 0xFF) << 8) | (data[i + 1] & 0xFF);
                if (segLen < 2 || i + segLen > data.length) break;
                boolean sof = (marker >= 0xC0 && marker <= 0xC3) || (marker >= 0xC5 && marker <= 0xC7)
                        || (marker >= 0xC9 && marker <= 0xCB) || (marker >= 0xCD && marker <= 0xCF);
                if (sof && segLen >= 7) {
                    int h = ((data[i + 3] & 0xFF) << 8) | (data[i + 4] & 0xFF);
                    int w = ((data[i + 5] & 0xFF) << 8) | (data[i + 6] & 0xFF);
                    return w > 0 && h > 0 ? new int[]{w, h} : null;
                }
                i += segLen;
            }
            return null;
        }
        if (b0 == 'R' && b1 == 'I' && data.length >= 30) {
            String chunk = new String(data, 12, 4, StandardCharsets.US_ASCII);
            if ("VP8 ".equals(chunk)) {
                int w = ((data[26] & 0xFF) | ((data[27] & 0xFF) << 8)) & 0x3FFF;
                int h = ((data[28] & 0xFF) | ((data[29] & 0xFF) << 8)) & 0x3FFF;
                return w > 0 && h > 0 ? new int[]{w, h} : null;
            }
            if ("VP8L".equals(chunk) && data.length >= 25) {
                int bits = (data[21] & 0xFF) | ((data[22] & 0xFF) << 8)
                        | ((data[23] & 0xFF) << 16) | ((data[24] & 0xFF) << 24);
                int w = (bits & 0x3FFF) + 1;
                int h = ((bits >> 14) & 0x3FFF) + 1;
                return w > 0 && h > 0 ? new int[]{w, h} : null;
            }
            if ("VP8X".equals(chunk)) {
                int w = 1 + ((data[24] & 0xFF) | ((data[25] & 0xFF) << 8) | ((data[26] & 0xFF) << 16));
                int h = 1 + ((data[27] & 0xFF) | ((data[28] & 0xFF) << 8) | ((data[29] & 0xFF) << 16));
                return w > 0 && h > 0 ? new int[]{w, h} : null;
            }
        }
        return null;
    }

    private static final class Archive {
        final ZipFile zip;
        int remaining = 24 * MIB;
        int imageBudget = 32 * MIB;

        Archive(ZipFile zip) { this.zip = zip; }

        private static final class ExtractedImage {
            final String name;
            final int width, height;
            final byte[] bytes;
            ExtractedImage(String name, int width, int height, byte[] bytes) {
                this.name = name;
                this.width = width;
                this.height = height;
                this.bytes = bytes;
            }
        }

        private Document document(String path, boolean xml) throws IOException {
            ZipEntry entry = zip.getEntry(path);
            if (entry == null || entry.isDirectory()) throw new IOException("EPUB 缺少目录或正文文件");
            int limit = Math.min(4 * MIB, remaining);
            if (entry.getSize() > limit) throw new IOException("EPUB 章节或解压后的内容过大");
            try (InputStream in = zip.getInputStream(entry)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                CRC32 crc = new CRC32();
                byte[] block = new byte[8192];
                for (int n; (n = in.read(block)) >= 0;) {
                    if (out.size() + n > limit) throw new IOException("EPUB 章节或解压后的内容过大");
                    crc.update(block, 0, n);
                    out.write(block, 0, n);
                }
                if (entry.getSize() != out.size() || entry.getCrc() != crc.getValue()) {
                    throw new IOException("EPUB 正文或目录校验失败，请重新获取文件");
                }
                remaining -= out.size();
                return Jsoup.parse(new ByteArrayInputStream(out.toByteArray()), null, "",
                        xml ? Parser.xmlParser() : Parser.htmlParser());
            }
        }

        private static String path(String base, String href) throws IOException {
            String local = href.split("[?#]", 2)[0];
            String decoded;
            try {
                decoded = URLDecoder.decode(local.replace("+", "%2B"), "UTF-8");
            } catch (IllegalArgumentException e) {
                decoded = local;
            }
            if (decoded.startsWith("/") || decoded.contains(":") || decoded.contains("\\")) {
                throw new IOException("EPUB 包含无效的章节路径");
            }
            Path name = Paths.get(base).resolve(decoded).normalize();
            if (name.startsWith("..")) throw new IOException("EPUB 章节路径超出书籍目录");
            return name.toString();
        }

        private static String localName(Element element) {
            String name = element.normalName();
            return name.substring(name.lastIndexOf(':') + 1);
        }

        private static List<Element> entries(Document doc, String group, String tag) {
            List<Element> result = new ArrayList<>();
            for (Element element : doc.getAllElements()) {
                if (localName(element).equals(tag) && element.parent() != null
                        && localName(element.parent()).equals(group)) result.add(element);
            }
            return result;
        }

        private static String metadata(Document opf, String tag, String fallback) {
            for (Element el : opf.getAllElements()) {
                if (localName(el).equals(tag) && !el.text().isEmpty()) return el.text();
            }
            return fallback;
        }

        private static boolean isRasterImage(String mime, String href) {
            String normalized = mime == null ? "" : mime.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            if ("image/jpeg".equals(normalized) || "image/jpg".equals(normalized)
                    || "image/png".equals(normalized) || "image/webp".equals(normalized)
                    || "image/gif".equals(normalized)) return true;
            if (!normalized.isEmpty() && !"application/octet-stream".equals(normalized)) return false;
            String clean = href == null ? "" : href.split("[?#]", 2)[0].toLowerCase(Locale.ROOT);
            return clean.endsWith(".jpg") || clean.endsWith(".jpeg") || clean.endsWith(".png")
                    || clean.endsWith(".webp") || clean.endsWith(".gif");
        }

        private static boolean isHtml(String mime) {
            String normalized = mime == null ? "" : mime.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            return "application/xhtml+xml".equals(normalized) || "text/html".equals(normalized);
        }

        private static boolean hasProperty(Element item, String token) {
            String props = item.attr("properties").trim();
            if (props.isEmpty()) return false;
            for (String part : props.split("\\s+")) {
                if (token.equals(part)) return true;
            }
            return false;
        }

        private byte[] readBounded(String zipPath, int maxBytes) {
            ZipEntry entry = zip.getEntry(zipPath);
            if (entry == null || entry.isDirectory() || entry.getSize() <= 0 || entry.getSize() > maxBytes) {
                return null;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                CRC32 crc = new CRC32();
                byte[] block = new byte[8192];
                for (int n; (n = in.read(block)) >= 0;) {
                    if (out.size() + n > maxBytes) return null;
                    crc.update(block, 0, n);
                    out.write(block, 0, n);
                }
                if (entry.getSize() != out.size() || entry.getCrc() != crc.getValue()) return null;
                return out.toByteArray();
            } catch (IOException ignored) {
                return null;
            }
        }

        private static boolean isSiteLogo(String path, String alt) {
            String lowerPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
            String lowerAlt = alt == null ? "" : alt.toLowerCase(Locale.ROOT);
            return lowerPath.contains("wikisource-logo") || lowerPath.contains("wikimedia-logo")
                    || lowerPath.contains("wikimedia_logo") || lowerAlt.contains("wikisource logo");
        }

        private byte[] readCover(String zipPath) {
            if (isSiteLogo(zipPath, null)) return null;
            byte[] bytes = readBounded(zipPath, 4 * MIB);
            return looksLikeImage(bytes) ? bytes : null;
        }

        private byte[] coverFromXhtml(String xhtmlPath) {
            byte[] bytes = readBounded(xhtmlPath, 256 * 1024);
            if (bytes == null) return null;
            Document doc;
            try {
                doc = Jsoup.parse(new ByteArrayInputStream(bytes), null, "", Parser.xmlParser());
            } catch (IOException ignored) {
                return null;
            }
            String xhtmlFolder = xhtmlPath.substring(0, xhtmlPath.lastIndexOf('/') + 1);
            for (Element el : doc.getAllElements()) {
                String tag = localName(el);
                String src = "";
                if ("img".equals(tag)) src = el.attr("src").trim();
                else if ("image".equals(tag)) {
                    src = el.attr("xlink:href").trim();
                    if (src.isEmpty()) src = el.attr("href").trim();
                }
                if (src.isEmpty() || isSiteLogo(src, el.attr("alt"))) continue;
                try {
                    byte[] cover = readCover(path(xhtmlFolder, src));
                    if (cover != null) return cover;
                } catch (IOException | IllegalArgumentException ignored) { }
            }
            return null;
        }

        private byte[] extractCover(Document opf, String folder,
                                    List<Element> manifestItems, Map<String, Element> manifest) {
            for (Element item : manifestItems) {
                try {
                    if (hasProperty(item, "cover-image")
                            && isRasterImage(item.attr("media-type"), item.attr("href"))) {
                        byte[] cover = readCover(path(folder, item.attr("href")));
                        if (cover != null) return cover;
                    }
                } catch (Exception ignored) { }
            }
            for (Element el : opf.getAllElements()) {
                try {
                    if (!localName(el).equals("meta") || !"cover".equalsIgnoreCase(el.attr("name").trim())) continue;
                    String content = el.attr("content").trim();
                    if (content.isEmpty()) continue;
                    Element item = manifest.get(content);
                    if (item != null) {
                        String mime = item.attr("media-type"), href = item.attr("href");
                        if (isRasterImage(mime, href)) {
                            byte[] cover = readCover(path(folder, href));
                            if (cover != null) return cover;
                        } else if (isHtml(mime)) {
                            byte[] cover = coverFromXhtml(path(folder, href));
                            if (cover != null) return cover;
                        }
                    } else {
                        for (Element candidate : manifestItems) {
                            String href = candidate.attr("href").trim();
                            if (href.equals(content) && isRasterImage(candidate.attr("media-type"), href)) {
                                byte[] cover = readCover(path(folder, href));
                                if (cover != null) return cover;
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }
            for (Element ref : entries(opf, "guide", "reference")) {
                try {
                    if (!"cover".equalsIgnoreCase(ref.attr("type").trim())) continue;
                    String href = ref.attr("href").trim();
                    if (href.isEmpty()) continue;
                    String refPath = path(folder, href);
                    byte[] cover = isRasterImage("", href) ? readCover(refPath) : coverFromXhtml(refPath);
                    if (cover != null) return cover;
                } catch (Exception ignored) { }
            }
            for (Element item : manifestItems) {
                try {
                    String id = item.attr("id").trim().toLowerCase(Locale.ROOT);
                    if (("cover".equals(id) || "cover-image".equals(id) || "cover_image".equals(id))
                            && isRasterImage(item.attr("media-type"), item.attr("href"))) {
                        byte[] cover = readCover(path(folder, item.attr("href")));
                        if (cover != null) return cover;
                    }
                } catch (Exception ignored) { }
            }
            List<Element> spine = entries(opf, "spine", "itemref");
            if (!spine.isEmpty()) {
                try {
                    Element first = manifest.get(spine.get(0).attr("idref"));
                    if (first != null && isHtml(first.attr("media-type"))) {
                        String id = first.attr("id").toLowerCase(Locale.ROOT);
                        String href = first.attr("href").toLowerCase(Locale.ROOT);
                        if (id.contains("cover") || id.contains("titlepage")
                                || href.contains("cover") || href.contains("titlepage")) {
                            byte[] cover = coverFromXhtml(path(folder, first.attr("href")));
                            if (cover != null) return cover;
                        }
                    }
                } catch (Exception ignored) { }
            }
            return null;
        }

        private static final class TocEntry {
            final String file, fragment, rawFragment, title;
            final int level;
            TocEntry(String file, String fragment, String rawFragment, String title, int level) {
                this.file = file;
                this.fragment = fragment;
                this.rawFragment = rawFragment;
                this.title = title;
                this.level = Math.max(0, Math.min(3, level));
            }
        }

        private static final class AnchorCandidate {
            final int offset, order, level;
            final String title;
            AnchorCandidate(int offset, int order, String title, int level) {
                this.offset = offset;
                this.order = order;
                this.title = title;
                this.level = level;
            }
        }

        private static boolean hasToken(String value, String token) {
            if (value == null || value.trim().isEmpty()) return false;
            for (String part : value.trim().split("\\s+")) {
                if (token.equalsIgnoreCase(part)) return true;
            }
            return false;
        }

        private static String decodeFragment(String raw) {
            if (raw == null || raw.isEmpty()) return "";
            try {
                return URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8");
            } catch (IllegalArgumentException | UnsupportedEncodingException ignored) {
                return raw;
            }
        }

        private static TocEntry tocEntry(String tocFolder, String href, String label, int level) {
            if (href == null || label == null) return null;
            String cleanLabel = label.replaceAll("\\s+", " ").trim();
            if (cleanLabel.isEmpty()) return null;
            String[] parts = href.trim().split("#", 2);
            String filePart = parts[0].split("\\?", 2)[0];
            if (filePart.isEmpty()) return null;
            String rawFrag = parts.length > 1 ? parts[1] : "";
            try {
                String filePath = path(tocFolder, filePart);
                return new TocEntry(filePath, decodeFragment(rawFrag), rawFrag, cleanLabel, level);
            } catch (IOException | IllegalArgumentException ignored) {
                return null;
            }
        }

        private static void addToc(Map<String, List<TocEntry>> map, TocEntry entry, int[] count) {
            if (entry == null || count[0] >= Book.MAX_CHAPTERS) return;
            map.computeIfAbsent(entry.file, k -> new ArrayList<>()).add(entry);
            count[0]++;
        }

        private static int navLinkLevel(Element link, Element nav) {
            int lists = 0;
            for (Element p = link.parent(); p != null && p != nav; p = p.parent()) {
                String tag = localName(p);
                if ("ol".equals(tag) || "ul".equals(tag)) lists++;
            }
            return Math.max(0, lists - 1);
        }

        private Map<String, List<TocEntry>> readNav(Element nav, String navFolder) {
            Map<String, List<TocEntry>> map = new HashMap<>();
            int[] count = {0};
            for (Element link : nav.getElementsByTag("a")) {
                addToc(map, tocEntry(navFolder, link.attr("href"), link.text(), navLinkLevel(link, nav)), count);
                if (count[0] >= Book.MAX_CHAPTERS) break;
            }
            return map;
        }

        private static int countEntries(Map<String, List<TocEntry>> map) {
            int n = 0;
            for (List<TocEntry> list : map.values()) n += list.size();
            return n;
        }

        private Map<String, List<TocEntry>> readToc(Document opf, String folder,
                                                    List<Element> manifestItems, Map<String, Element> manifest) {
            Map<String, List<TocEntry>> navToc = Collections.emptyMap();
            Map<String, List<TocEntry>> fallbackNavToc = Collections.emptyMap();
            for (Element item : manifestItems) {
                if (!hasProperty(item, "nav") || !isHtml(item.attr("media-type"))) continue;
                try {
                    String navPath = path(folder, item.attr("href"));
                    String navFolder = navPath.substring(0, navPath.lastIndexOf('/') + 1);
                    Document navDoc = document(navPath, false);
                    for (Element nav : navDoc.getElementsByTag("nav")) {
                        if (fallbackNavToc.isEmpty()) fallbackNavToc = readNav(nav, navFolder);
                        if (hasToken(nav.attr("epub:type"), "toc")
                                || hasToken(nav.attr("type"), "toc")
                                || hasToken(nav.attr("role"), "doc-toc")) {
                            Map<String, List<TocEntry>> candidate = readNav(nav, navFolder);
                            if (countEntries(candidate) > countEntries(navToc)) navToc = candidate;
                        }
                    }
                } catch (IOException | IllegalArgumentException ignored) { }
                break;
            }

            Map<String, List<TocEntry>> ncxToc = Collections.emptyMap();
            Element ncxItem = null;
            for (Element spineEl : opf.getAllElements()) {
                if ("spine".equals(localName(spineEl))) {
                    String tocId = spineEl.attr("toc").trim();
                    if (!tocId.isEmpty()) ncxItem = manifest.get(tocId);
                    break;
                }
            }
            if (ncxItem == null) {
                for (Element item : manifestItems) {
                    String mime = item.attr("media-type").split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                    String href = item.attr("href").trim().toLowerCase(Locale.ROOT);
                    if ("application/x-dtbncx+xml".equals(mime) || href.endsWith(".ncx")) {
                        ncxItem = item;
                        break;
                    }
                }
            }
            if (ncxItem != null) {
                try {
                    String ncxPath = path(folder, ncxItem.attr("href"));
                    String ncxFolder = ncxPath.substring(0, ncxPath.lastIndexOf('/') + 1);
                    Document ncx = document(ncxPath, true);
                    Map<String, List<TocEntry>> map = new HashMap<>();
                    int[] count = {0};
                    for (Element el : ncx.getAllElements()) {
                        if (!"navpoint".equals(localName(el))) continue;
                        String label = "", src = "";
                        for (Element child : el.children()) {
                            String ctag = localName(child);
                            if ("navlabel".equals(ctag) && label.isEmpty()) {
                                for (Element gchild : child.children()) {
                                    if ("text".equals(localName(gchild))) { label = gchild.text(); break; }
                                }
                            } else if ("content".equals(ctag) && src.isEmpty()) {
                                src = child.attr("src");
                            }
                        }
                        int level = 0;
                        for (Element p = el.parent(); p != null; p = p.parent()) {
                            if ("navpoint".equals(localName(p))) level++;
                        }
                        addToc(map, tocEntry(ncxFolder, src, label, level), count);
                        if (count[0] >= Book.MAX_CHAPTERS) break;
                    }
                    ncxToc = map;
                } catch (IOException | IllegalArgumentException ignored) { }
            }

            int navCount = countEntries(navToc), ncxCount = countEntries(ncxToc);
            if (navCount >= 2 && navCount >= ncxCount) return navToc;
            if (ncxCount > navCount && ncxCount > 0) return ncxToc;
            if (navCount > 0) return navToc;
            return fallbackNavToc;
        }

        private static String pickHeading(Element body, String bookTitle) {
            String first = "";
            for (Element h : body.select("h1,h2,h3,h4")) {
                String text = h.text().replaceAll("\\s+", " ").trim();
                if (text.isEmpty()) continue;
                if (first.isEmpty()) first = text;
                if (!sameTitle(text, bookTitle)) return text;
            }
            return first;
        }

        private static Element findAnchor(Element body, TocEntry entry) {
            Element target = body.getElementById(entry.fragment);
            if (target != null) return target;
            if (!entry.rawFragment.isEmpty() && !entry.rawFragment.equals(entry.fragment)) {
                target = body.getElementById(entry.rawFragment);
                if (target != null) return target;
            }
            for (Element a : body.getElementsByTag("a")) {
                String name = a.attr("name");
                if (name.equals(entry.fragment)
                        || (!entry.rawFragment.isEmpty() && name.equals(entry.rawFragment))) {
                    return a;
                }
            }
            return null;
        }

        private static boolean isSubheadingElement(Element el, String bookTitle) {
            String tag = localName(el);
            String txt = el.text().replaceAll("\\s+", " ").trim();
            if (txt.length() < 2 || txt.length() > 60 || sameTitle(txt, bookTitle)) return false;
            if ("h1".equals(tag) || "h2".equals(tag) || "h3".equals(tag)
                    || "h4".equals(tag) || "h5".equals(tag) || "h6".equals(tag)) {
                return true;
            }
            if (!"p".equals(tag) && !"div".equals(tag)) return false;
            if (txt.length() > 45 || txt.indexOf('。') >= 0 || txt.indexOf('；') >= 0) return false;
            for (Element desc : el.getAllElements()) {
                if (desc == el) continue;
                String dt = localName(desc);
                if ("p".equals(dt) || "div".equals(dt) || "table".equals(dt) || "ul".equals(dt)
                        || "ol".equals(dt) || "blockquote".equals(dt)
                        || (dt.length() == 2 && dt.charAt(0) == 'h' && dt.charAt(1) >= '1' && dt.charAt(1) <= '6')) {
                    return false;
                }
            }
            String cls = el.attr("class").toLowerCase(Locale.ROOT);
            if (!cls.isEmpty() && !cls.contains("caption") && !cls.contains("footnote") && !cls.contains("note")
                    && (cls.contains("subhead") || cls.contains("subtitle") || cls.contains("heading")
                    || cls.contains("title") || cls.contains("sec-"))) {
                return true;
            }
            List<Element> bolds = el.select("b,strong");
            if (bolds.size() == 1) {
                String btxt = bolds.get(0).text().replaceAll("\\s+", " ").trim();
                return btxt.equals(txt);
            }
            return false;
        }

        Book parse(String id, String fallback) throws IOException {
            if (zip.size() > 10000) throw new IOException("EPUB 文件条目过多");
            if (zip.getEntry("META-INF/encryption.xml") != null) throw new IOException("暂不支持加密 EPUB");
            Document container = document("META-INF/container.xml", true);
            List<Element> roots = entries(container, "rootfiles", "rootfile");
            if (roots.isEmpty() || !roots.get(0).hasAttr("full-path")) throw new IOException("找不到 EPUB 内容清单");
            String opfName = path("", roots.get(0).attr("full-path"));
            String folder = opfName.substring(0, opfName.lastIndexOf('/') + 1);
            Document opf = document(opfName, true);
            String title = metadata(opf, "title", fallback);
            String author = metadata(opf, "creator", "");
            List<Element> manifestItems = entries(opf, "manifest", "item");
            Map<String, Element> manifest = new HashMap<>();
            for (Element item : manifestItems) manifest.put(item.attr("id"), item);
            Map<String, List<TocEntry>> toc = readToc(opf, folder, manifestItems, manifest);
            Map<String, List<TocEntry>> tocLower = new HashMap<>();
            for (Map.Entry<String, List<TocEntry>> e : toc.entrySet()) {
                tocLower.putIfAbsent(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
            }
            boolean hasRichToc = countEntries(toc) >= 2;
            List<Book.Chapter> chapters = new ArrayList<>();
            List<Book.Image> bookImages = new ArrayList<>();
            ArrayList<Integer> bookSubheadings = new ArrayList<>();
            Map<String, ExtractedImage> extractedByPath = new HashMap<>();
            StringBuilder text = new StringBuilder();
            int refs = 0, lastStart = -1;
            for (Element ref : entries(opf, "spine", "itemref")) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                if (++refs > 5000) throw new IOException("EPUB 目录过长");
                Element item = manifest.get(ref.attr("idref"));
                if (item == null) throw new IOException("EPUB 目录引用不完整");
                String mime = item.attr("media-type").trim();
                if (!"application/xhtml+xml".equalsIgnoreCase(mime) && !"text/html".equalsIgnoreCase(mime)) continue;
                String filePath = path(folder, item.attr("href"));
                Document page = document(filePath, false);
                Element body = page.body();
                String xhtmlFolder = filePath.substring(0, filePath.lastIndexOf('/') + 1);
                String itemIdLower = item.attr("id").toLowerCase(Locale.ROOT);
                String itemHrefLower = item.attr("href").toLowerCase(Locale.ROOT);
                boolean isCoverPage = refs == 1 && body.text().trim().isEmpty()
                        && (itemIdLower.contains("cover") || itemIdLower.contains("titlepage")
                        || itemHrefLower.contains("cover") || itemHrefLower.contains("titlepage"));
                List<ExtractedImage> pageImages = new ArrayList<>();
                String imgSentinel = null;
                if (!isCoverPage) {
                    for (Element media : body.select("img,svg")) {
                        if (media.parent() == null) continue;
                        if (bookImages.size() + pageImages.size() >= Book.MAX_IMAGES) break;
                        String tag = localName(media);
                        String src = "", alt = "";
                        if ("img".equals(tag)) {
                            src = media.attr("src").trim();
                            alt = media.attr("alt");
                        } else if ("svg".equals(tag)) {
                            for (Element child : media.getAllElements()) {
                                if ("image".equals(localName(child))) {
                                    src = child.attr("xlink:href").trim();
                                    if (src.isEmpty()) src = child.attr("href").trim();
                                    if (!src.isEmpty()) break;
                                }
                            }
                        }
                        if (src.isEmpty() || isSiteLogo(src, alt)) continue;
                        String imgZipPath;
                        try {
                            imgZipPath = path(xhtmlFolder, src);
                        } catch (IOException | IllegalArgumentException ignored) {
                            continue;
                        }
                        if (isSiteLogo(imgZipPath, alt)) continue;
                        ExtractedImage ex = extractedByPath.get(imgZipPath);
                        if (ex == null && imageBudget > 0) {
                            byte[] imgBytes = readBounded(imgZipPath, Math.min(4 * MIB, imageBudget));
                            int[] dim = imageSize(imgBytes);
                            if (dim != null && dim[0] >= 32 && dim[1] >= 32 && dim[0] <= 8192 && dim[1] <= 8192) {
                                imageBudget -= imgBytes.length;
                                String imgName = "img-" + extractedByPath.size() + imageExtension(imgBytes);
                                ex = new ExtractedImage(imgName, dim[0], dim[1], imgBytes);
                                extractedByPath.put(imgZipPath, ex);
                            }
                        }
                        if (ex != null) {
                            if (imgSentinel == null) {
                                String bodyText = body.wholeText();
                                imgSentinel = "\uE000IMG";
                                while (bodyText.contains(imgSentinel)) imgSentinel += "X";
                            }
                            media.before("\n" + imgSentinel + pageImages.size() + "\uE002\n");
                            media.remove();
                            pageImages.add(ex);
                        }
                    }
                }
                body.select("script,style,svg,iframe,noscript,object,template,[hidden]").remove();
                String headingLabel = pickHeading(body, title);
                String pageTitle = page.title().replaceAll("\\s+", " ").trim();
                String fallbackLabel = !headingLabel.isEmpty() ? headingLabel : pageTitle;
                String subSentinel = null;
                int pageSubCount = 0;
                for (Element cand : body.select("h1,h2,h3,h4,h5,h6,p,div")) {
                    if (bookSubheadings.size() + pageSubCount >= Book.MAX_SUBHEADINGS) break;
                    if (!isSubheadingElement(cand, title)) continue;
                    if (subSentinel == null) {
                        String bodyText = body.wholeText();
                        subSentinel = "\uE000SUB";
                        while (bodyText.contains(subSentinel)) subSentinel += "X";
                    }
                    cand.prependText(subSentinel + pageSubCount + "\uE003");
                    pageSubCount++;
                }
                List<TocEntry> fileToc = toc.get(filePath);
                if (fileToc == null) fileToc = tocLower.get(filePath.toLowerCase(Locale.ROOT));
                List<TocEntry> anchored = new ArrayList<>();
                String sentinel = null;
                if (fileToc != null && !fileToc.isEmpty()) {
                    for (TocEntry entry : fileToc) {
                        if (entry.fragment.isEmpty()) continue;
                        Element target = findAnchor(body, entry);
                        if (target != null) {
                            if (sentinel == null) {
                                String bodyText = body.wholeText();
                                sentinel = "\uE000PF";
                                while (bodyText.contains(sentinel)) sentinel += "X";
                            }
                            target.prependText(sentinel + anchored.size() + "\uE001");
                            anchored.add(entry);
                        }
                    }
                }
                for (Element block : body.select("p,li,div,h1,h2,h3,h4,h5,h6,blockquote,tr,section")) {
                    block.appendText("\n");
                }
                String raw = body.wholeText().replaceAll("[\\t \\x0B\\f\\u00a0]+", " ")
                        .replaceAll(" *[\\r\\n][\\r\\n ]*", "\n");
                int[] anchorOffsets = new int[anchored.size()];
                Arrays.fill(anchorOffsets, -1);
                int[] pageImgOffsets = new int[pageImages.size()];
                Arrays.fill(pageImgOffsets, -1);
                int[] pageSubOffsets = new int[pageSubCount];
                Arrays.fill(pageSubOffsets, -1);
                String unstripped = raw;
                if (sentinel != null || imgSentinel != null || subSentinel != null) {
                    StringBuilder clean = new StringBuilder(raw.length());
                    int pos = 0;
                    int slen = sentinel == null ? 0 : sentinel.length();
                    int ilen = imgSentinel == null ? 0 : imgSentinel.length();
                    int ulen = subSentinel == null ? 0 : subSentinel.length();
                    while (pos < raw.length()) {
                        int aHit = sentinel == null ? -1 : raw.indexOf(sentinel, pos);
                        int iHit = imgSentinel == null ? -1 : raw.indexOf(imgSentinel, pos);
                        int uHit = subSentinel == null ? -1 : raw.indexOf(subSentinel, pos);
                        int hit = -1, kind = -1;
                        if (aHit >= 0) { hit = aHit; kind = 0; }
                        if (iHit >= 0 && (hit < 0 || iHit < hit)) { hit = iHit; kind = 1; }
                        if (uHit >= 0 && (hit < 0 || uHit < hit)) { hit = uHit; kind = 2; }
                        if (hit < 0) {
                            clean.append(raw, pos, raw.length());
                            break;
                        }
                        clean.append(raw, pos, hit);
                        char endChar = kind == 1 ? '\uE002' : (kind == 2 ? '\uE003' : '\uE001');
                        int mlen = kind == 1 ? ilen : (kind == 2 ? ulen : slen);
                        int endMark = raw.indexOf(endChar, hit + mlen);
                        if (endMark > hit + mlen) {
                            try {
                                int idx = Integer.parseInt(raw.substring(hit + mlen, endMark));
                                if (kind == 1) {
                                    if (idx >= 0 && idx < pageImgOffsets.length && pageImgOffsets[idx] < 0) {
                                        pageImgOffsets[idx] = clean.length();
                                        clean.append(Book.IMAGE_MARK);
                                    }
                                } else if (kind == 2) {
                                    if (idx >= 0 && idx < pageSubOffsets.length && pageSubOffsets[idx] < 0) {
                                        pageSubOffsets[idx] = clean.length();
                                    }
                                } else {
                                    if (idx >= 0 && idx < anchorOffsets.length && anchorOffsets[idx] < 0) {
                                        anchorOffsets[idx] = clean.length();
                                    }
                                }
                                pos = endMark + 1;
                                continue;
                            } catch (NumberFormatException ignored) { }
                        }
                        clean.append(raw.charAt(hit));
                        pos = hit + 1;
                    }
                    unstripped = clean.toString();
                }
                int leadTrim = 0, endTrim = unstripped.length();
                while (leadTrim < endTrim && Character.isWhitespace(unstripped.charAt(leadTrim))) leadTrim++;
                while (endTrim > leadTrim && Character.isWhitespace(unstripped.charAt(endTrim - 1))) endTrim--;
                String prose = unstripped.substring(leadTrim, endTrim);
                if (prose.isEmpty()) continue;
                if (text.length() + prose.length() + 2 > Book.MAX_CHARS) throw new IOException("EPUB 文字过多");
                if (text.length() != 0) text.append("\n\n");
                int base = text.length();
                for (int j = 0; j < pageImages.size() && bookImages.size() < Book.MAX_IMAGES; j++) {
                    if (pageImgOffsets[j] < 0) continue;
                    int rel = pageImgOffsets[j] - leadTrim;
                    if (rel >= 0 && rel < prose.length() && prose.charAt(rel) == Book.IMAGE_MARK) {
                        ExtractedImage ex = pageImages.get(j);
                        bookImages.add(new Book.Image(ex.name, base + rel, ex.width, ex.height, ex.bytes));
                    }
                }
                for (int j = 0; j < pageSubCount && bookSubheadings.size() < Book.MAX_SUBHEADINGS; j++) {
                    if (pageSubOffsets[j] < 0) continue;
                    int rel = Math.max(0, pageSubOffsets[j] - leadTrim);
                    while (rel < prose.length() && (prose.charAt(rel) == ' ' || prose.charAt(rel) == '\t')) rel++;
                    if (rel < prose.length() && (rel == 0 || prose.charAt(rel - 1) == '\n')
                            && prose.charAt(rel) != Book.IMAGE_MARK) {
                        int abs = base + rel;
                        if (bookSubheadings.isEmpty() || abs > bookSubheadings.get(bookSubheadings.size() - 1)) {
                            bookSubheadings.add(abs);
                        }
                    }
                }
                if (fileToc != null && !fileToc.isEmpty()) {
                    List<AnchorCandidate> candidates = new ArrayList<>();
                    int order = 0, aIdx = 0;
                    for (TocEntry entry : fileToc) {
                        if (entry.fragment.isEmpty()) {
                            candidates.add(new AnchorCandidate(0, order++, entry.title, entry.level));
                        } else if (aIdx < anchored.size() && anchored.get(aIdx) == entry) {
                            int rawOff = anchorOffsets[aIdx++];
                            if (rawOff >= 0) {
                                int off = Math.max(0, rawOff - leadTrim);
                                while (off < prose.length() && Character.isWhitespace(prose.charAt(off))) off++;
                                if (off < prose.length()) candidates.add(new AnchorCandidate(off, order++, entry.title, entry.level));
                            }
                        }
                    }
                    candidates.sort((a, b) -> a.offset != b.offset
                            ? Integer.compare(a.offset, b.offset) : Integer.compare(a.order, b.order));
                    List<AnchorCandidate> deduped = new ArrayList<>();
                    for (AnchorCandidate c : candidates) {
                        if (deduped.isEmpty() || c.offset > deduped.get(deduped.size() - 1).offset) {
                            deduped.add(c);
                        }
                    }
                    if (deduped.isEmpty()) {
                        TocEntry firstToc = fileToc.get(0);
                        String label = firstToc.title;
                        if (label.isEmpty()) label = fallbackLabel.isEmpty() ? "第 " + (chapters.size() + 1) + " 节" : fallbackLabel;
                        deduped.add(new AnchorCandidate(0, 0, label, firstToc.level));
                    }
                    if (chapters.isEmpty() && deduped.get(0).offset > 0 && chapters.size() < Book.MAX_CHAPTERS) {
                        String label = !fallbackLabel.isEmpty() && !sameTitle(fallbackLabel, deduped.get(0).title)
                                ? fallbackLabel : (!title.isEmpty() && !sameTitle(title, deduped.get(0).title) ? title : "开篇");
                        chapters.add(new Book.Chapter(label, 0));
                        lastStart = 0;
                    }
                    for (AnchorCandidate c : deduped) {
                        int abs = base + c.offset;
                        if (chapters.size() >= Book.MAX_CHAPTERS) break;
                        if (abs <= lastStart) continue;
                        chapters.add(new Book.Chapter(c.title, abs, c.level));
                        lastStart = abs;
                    }
                } else if (chapters.size() < Book.MAX_CHAPTERS && base > lastStart) {
                    boolean hasDistinctHeading = !headingLabel.isEmpty() && !sameTitle(headingLabel, title);
                    if (hasRichToc && !chapters.isEmpty() && !hasDistinctHeading) {
                        // Continuation chunk split out by Calibre/converters: append prose to current chapter.
                    } else {
                        List<Book.Chapter> inline = !hasRichToc ? matchChapters(HEADING, prose, 1) : Collections.emptyList();
                        if (!inline.isEmpty() && !(inline.size() == 1 && "开篇".equals(inline.get(0).title))) {
                            for (int ci = 0; ci < inline.size() && chapters.size() < Book.MAX_CHAPTERS; ci++) {
                                Book.Chapter c = inline.get(ci);
                                if (ci == 0 && "开篇".equals(c.title) && !chapters.isEmpty()) {
                                    // Skip synthetic "开篇" before an explicit heading mid-book (e.g. repeated book-title banner).
                                    String prefixLine = firstNonEmptyLine(prose, 0, c.start < prose.length() ? inline.get(1).start : prose.length());
                                    if (sameTitle(prefixLine, title)) continue;
                                }
                                int abs = base + c.start;
                                if (abs <= lastStart) continue;
                                chapters.add(new Book.Chapter(c.title, abs));
                                lastStart = abs;
                            }
                        } else {
                            String proseHeading = extractFirstHeading(prose, title);
                            String label = hasDistinctHeading ? headingLabel : proseHeading;
                            if (label.isEmpty() && !pageTitle.isEmpty() && !sameTitle(pageTitle, title)) label = pageTitle;
                            if (label.isEmpty()) label = extractShortFirstLine(prose, 0, prose.length(), title);
                            if (label.isEmpty()) label = !fallbackLabel.isEmpty() ? fallbackLabel : "第 " + (chapters.size() + 1) + " 节";
                            chapters.add(new Book.Chapter(label, base));
                            lastStart = base;
                        }
                    }
                }
                text.append(prose);
            }
            if (chapters.isEmpty()) throw new IOException("没有找到可阅读的 EPUB 正文");
            String fullText = text.toString();
            if (chapters.size() == 1 || hasDegenerateChapters(chapters, title)) {
                List<Book.Chapter> repaired = repairChapters(fullText, title, chapters);
                if (repaired != null) chapters = repaired;
            }
            byte[] cover = extractCover(opf, folder, manifestItems, manifest);
            int[] subs = new int[bookSubheadings.size()];
            for (int i = 0; i < subs.length; i++) subs[i] = bookSubheadings.get(i);
            return new Book(id, title, author, fullText, chapters, bookImages, subs, cover);
        }
    }
}
