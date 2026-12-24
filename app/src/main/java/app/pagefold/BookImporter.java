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
            "(?im)^[ \\t　]*(第[〇零一二三四五六七八九十百千万两0-9０-９]+[章回节卷部篇集].{0,65}"
            + "|(?:chapter|part|book)\\h+[0-9ivxlcdm]+.{0,60}|前言|序章|序言|楔子|尾声|后记|引子)\\h*$");

    static Book read(File file, String name) throws IOException {
        return read(file, name, false);
    }

    static Book readDownload(File file, String title) throws IOException {
        return read(file, title + ".epub", true);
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

    static Book plain(String id, String title, String author, String content) throws IOException {
        String text = content.replace("\r\n", "\n").replace('\r', '\n')
                .replace("\ufeff", "").trim();
        if (text.isEmpty() || text.matches("(?s)[\\s　]*") || text.indexOf('\0') >= 0) {
            throw new IOException("没有找到可阅读的文字");
        }
        Matcher matcher = HEADING.matcher(text);
        List<Book.Chapter> chapters = new ArrayList<>();
        while (matcher.find() && chapters.size() < Book.MAX_CHAPTERS) {
            if (chapters.isEmpty() && matcher.start() != 0) chapters.add(new Book.Chapter("开篇", 0));
            chapters.add(new Book.Chapter(matcher.group(1), matcher.start()));
        }
        if (chapters.isEmpty()) chapters.add(new Book.Chapter(title, 0));
        return new Book(id, title, author, text, chapters);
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

    private static final class Archive {
        final ZipFile zip;
        int remaining = 24 * MIB;

        Archive(ZipFile zip) { this.zip = zip; }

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
            String decoded = URLDecoder.decode(local.replace("+", "%2B"), "UTF-8");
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
            Map<String, Element> manifest = new HashMap<>();
            for (Element item : entries(opf, "manifest", "item")) manifest.put(item.attr("id"), item);
            List<Book.Chapter> chapters = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            int refs = 0;
            for (Element ref : entries(opf, "spine", "itemref")) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                if (++refs > 5000) throw new IOException("EPUB 目录过长");
                Element item = manifest.get(ref.attr("idref"));
                if (item == null) throw new IOException("EPUB 目录引用不完整");
                String mime = item.attr("media-type").trim();
                if (!"application/xhtml+xml".equalsIgnoreCase(mime) && !"text/html".equalsIgnoreCase(mime)) continue;
                Document page = document(path(folder, item.attr("href")), false);
                Element body = page.body();
                body.select("script,style,svg,iframe,noscript,object,template,[hidden]").remove();
                Element heading = body.selectFirst("h1,h2,h3,h4");
                String label = heading == null ? page.title() : heading.text();
                for (Element block : body.select("p,li,div,h1,h2,h3,h4,h5,h6,blockquote,tr,section")) {
                    block.appendText("\n");
                }
                String prose = body.wholeText().replaceAll("[\\t \\x0B\\f\\u00a0]+", " ")
                        .replaceAll(" *[\\r\\n][\\r\\n ]*", "\n").trim();
                if (prose.isEmpty()) continue;
                if (text.length() + prose.length() + 2 > Book.MAX_CHARS) throw new IOException("EPUB 文字过多");
                if (text.length() != 0) text.append("\n\n");
                if (label.isEmpty()) label = "第 " + (chapters.size() + 1) + " 节";
                chapters.add(new Book.Chapter(label, text.length()));
                text.append(prose);
            }
            if (chapters.isEmpty()) throw new IOException("没有找到可阅读的 EPUB 正文");
            return new Book(id, title, author, text.toString(), chapters);
        }
    }
}
