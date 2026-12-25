package app.pagefold;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BookImporterTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    private File input(byte[] content) throws Exception {
        File file = dir.newFile();
        Files.write(file.toPath(), content);
        return file;
    }

    @Test public void usesContentForIdentityAndPreservesChapters() throws Exception {
        File file = input("\ufeff第一章 山\r\n听风。\r\n第二章 水\n望月。".getBytes(StandardCharsets.UTF_8));
        Book book = BookImporter.read(file, "日记.txt");
        assertEquals("日记", book.title);
        assertEquals(2, book.chapters.size());
        assertTrue(book.text.startsWith("第一章 山"));
        assertTrue(book.text.substring(book.chapters.get(1).start).startsWith("第二章 水"));
        assertEquals(book.id, BookImporter.read(file, "副本.TXT").id);
        assertNotEquals(book.id, BookImporter.read(input("另一本".getBytes("UTF-8")), "日记.txt").id);
    }

    @Test public void handlesLegacyChineseAndUtf16WithoutHeadings() throws Exception {
        for (String encoding : new String[]{"GB18030", "UTF-16"}) {
            Book book = BookImporter.read(input("今夜月明。".getBytes(Charset.forName(encoding))), "夜.txt");
            assertEquals("今夜月明。", book.text);
            assertEquals(1, book.chapters.size());
        }
    }

    private static void entry(ZipOutputStream zip, String path, String data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private File epub(boolean encrypted) throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
            if (encrypted) entry(zip, "META-INF/encryption.xml", "<encryption/>");
            entry(zip, "OPS/book.opf", "<package><metadata xmlns:dc='urn:dc'>" +
                    "<dc:title>远方</dc:title><dc:creator>林舟</dc:creator></metadata><manifest>" +
                    "<item id='b' href='b.xhtml' media-type='application/xhtml+xml'/>" +
                    "<item id='a' href='./chapter%201.xhtml#start' media-type='application/xhtml+xml'/>" +
                    "</manifest><spine><itemref idref='a'/><itemref idref='b'/></spine></package>");
            entry(zip, "OPS/b.xhtml", "<html><body><h2>回家</h2><p>归来</p></body></html>");
            entry(zip, "OPS/chapter 1.xhtml", "<html><body><h1>出发</h1><script>BAD</script>" +
                    "<p>黄昏<br/>初见</p><p>大海</p></body></html>");
        }
        return file;
    }

    @Test public void respectsSpineDecodedPathsAndTextOnly() throws Exception {
        Book book = BookImporter.read(epub(false), "书.epub");
        assertEquals("远方", book.title);
        assertEquals("林舟", book.author);
        assertEquals(2, book.chapters.size());
        assertEquals("出发", book.chapters.get(0).title);
        assertTrue(book.text.contains("黄昏\n初见"));
        assertTrue(book.text.indexOf("大海") < book.text.indexOf("归来"));
        assertFalse(book.text.contains("BAD"));
    }

    @Test public void rejectsUnusableAndOversizedFiles() throws Exception {
        assertThrows(IOException.class, () -> BookImporter.read(input(" \r\n ".getBytes()), "空.txt"));
        assertThrows(IOException.class, () -> BookImporter.read(input(new byte[]{1, 2, 3}), "坏.epub"));
        assertThrows(IOException.class, () -> BookImporter.read(epub(true), "加密.epub"));
        File large = dir.newFile();
        try (RandomAccessFile out = new RandomAccessFile(large, "rw")) {
            out.setLength(8 * 1024 * 1024 + 1);
        }
        assertThrows(IOException.class, () -> BookImporter.read(large, "长.txt"));
    }
    @Test public void utf8BomForbidsFallbackToLegacyEncoding() throws Exception {
        byte[] invalid = {(byte) 0xef, (byte) 0xbb, (byte) 0xbf, (byte) 0xd6, (byte) 0xd0, 65};
        assertThrows(IOException.class, () -> BookImporter.read(input(invalid), "编码.txt"));
    }

    @Test public void readsNamespacedContainerAndPackage() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml", "<c:container xmlns:c='urn:c'>" +
                    "<c:rootfiles><c:rootfile full-path='book.opf'/></c:rootfiles></c:container>");
            entry(zip, "book.opf", "<o:package xmlns:o='urn:o'><o:manifest>" +
                    "<o:item id='a' href='p.xhtml' media-type='application/xhtml+xml'/></o:manifest>" +
                    "<o:spine><o:itemref idref='a'/></o:spine></o:package>");
            entry(zip, "p.xhtml", "<html><body><p>晨光</p></body></html>");
        }
        assertEquals("晨光", BookImporter.read(file, "命名空间.epub").text);
    }

    @Test public void rejectsIncorrectEntryChecksum() throws Exception {
        byte[] bytes = Files.readAllBytes(epub(false).toPath());
        for (int i = 0; i + 20 < bytes.length; i++) {
            if (bytes[i] == 'P' && bytes[i + 1] == 'K' && bytes[i + 2] == 1 && bytes[i + 3] == 2) {
                bytes[i + 16] ^= 1;
                break;
            }
        }
        assertThrows(IOException.class, () -> BookImporter.read(input(bytes), "校验.epub"));
    }

    private static void entryBytes(ZipOutputStream zip, String path, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data);
        zip.closeEntry();
    }

    private static byte[] fakePng() {
        return new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    }

    private static byte[] fakeJpeg() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0};
    }

    private static byte[] flipCentralDirCrc(byte[] zipBytes, String name) {
        byte[] target = name.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i + 46 + target.length <= zipBytes.length; i++) {
            if (zipBytes[i] == 'P' && zipBytes[i + 1] == 'K' && zipBytes[i + 2] == 1 && zipBytes[i + 3] == 2) {
                int nameLen = (zipBytes[i + 28] & 0xFF) | ((zipBytes[i + 29] & 0xFF) << 8);
                if (nameLen == target.length) {
                    boolean match = true;
                    for (int k = 0; k < nameLen; k++) {
                        if (zipBytes[i + 46 + k] != target[k]) { match = false; break; }
                    }
                    if (match) {
                        zipBytes[i + 16] ^= 1;
                        return zipBytes;
                    }
                }
            }
        }
        throw new AssertionError("Entry not found: " + name);
    }

    @Test public void extractsEpub3CoverImageProperty() throws Exception {
        byte[] png = fakePng();
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='EPUB/content.opf'/></rootfiles></container>");
            entry(zip, "EPUB/content.opf", "<package><metadata/><manifest>"
                    + "<item id='c' properties='svg cover-image' href='media/cover.png' media-type='image/png'/>"
                    + "<item id='p' href='text/p.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine></package>");
            entryBytes(zip, "EPUB/media/cover.png", png);
            entry(zip, "EPUB/text/p.xhtml", "<html><body><p>正文</p></body></html>");
        }
        Book book = BookImporter.read(file, "epub3.epub");
        assertArrayEquals(png, book.cover);
        assertEquals("正文", book.text);
    }

    @Test public void extractsEpub2MetaCover() throws Exception {
        byte[] jpg = fakeJpeg();
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>");
            entry(zip, "content.opf", "<package><metadata><meta name='cover' content='cov'/></metadata><manifest>"
                    + "<item id='cov' href='cover.jpeg' media-type='image/jpeg'/>"
                    + "<item id='p' href='p.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine></package>");
            entryBytes(zip, "cover.jpeg", jpg);
            entry(zip, "p.xhtml", "<html><body><p>章节</p></body></html>");
        }
        assertArrayEquals(jpg, BookImporter.read(file, "epub2.epub").cover);
    }

    @Test public void extractsCoverFromGuideXhtmlSvgAndImg() throws Exception {
        byte[] jpg = fakeJpeg();
        File svgFile = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(svgFile))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OEBPS/book.opf'/></rootfiles></container>");
            entry(zip, "OEBPS/book.opf", "<package><manifest>"
                    + "<item id='p' href='ch.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine>"
                    + "<guide><reference type='cover' href='text/cover.xhtml'/></guide></package>");
            entry(zip, "OEBPS/text/cover.xhtml", "<html><body><svg xmlns:xlink='http://www.w3.org/1999/xlink'>"
                    + "<image xlink:href='../img/c.jpg'/></svg></body></html>");
            entryBytes(zip, "OEBPS/img/c.jpg", jpg);
            entry(zip, "OEBPS/ch.xhtml", "<html><body><p>一</p></body></html>");
        }
        assertArrayEquals(jpg, BookImporter.read(svgFile, "svg-cover.epub").cover);

        byte[] png = fakePng();
        File imgFile = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(imgFile))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>");
            entry(zip, "book.opf", "<package><manifest>"
                    + "<item id='p' href='ch.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine>"
                    + "<guide><reference type='cover' href='cover.xhtml'/></guide></package>");
            entry(zip, "cover.xhtml", "<html><body><img src='cover.png'/></body></html>");
            entryBytes(zip, "cover.png", png);
            entry(zip, "ch.xhtml", "<html><body><p>二</p></body></html>");
        }
        assertArrayEquals(png, BookImporter.read(imgFile, "img-cover.epub").cover);
    }

    @Test public void ignoresInvalidOversizedCorruptAndNonRasterCoversAndTxtHasNoCover() throws Exception {
        File badMagic = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(badMagic))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>");
            entry(zip, "book.opf", "<package><manifest>"
                    + "<item id='c1' properties='cover-image' href='not-image.png' media-type='image/png'/>"
                    + "<item id='c2' href='../outside.png' media-type='image/png'/>"
                    + "<item id='c3' href='vec.svg' media-type='image/svg+xml'/>"
                    + "<item id='p' href='p.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><metadata><meta name='cover' content='c2'/></metadata>"
                    + "<spine><itemref idref='p'/></spine></package>");
            entry(zip, "not-image.png", "not really a png file at all");
            entry(zip, "vec.svg", "<svg/>");
            entry(zip, "p.xhtml", "<html><body><p>照常导入</p></body></html>");
        }
        Book parsedBad = BookImporter.read(badMagic, "bad-cover.epub");
        assertNull(parsedBad.cover);
        assertEquals("照常导入", parsedBad.text);

        File oversized = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(oversized))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>");
            entry(zip, "book.opf", "<package><manifest>"
                    + "<item id='c' properties='cover-image' href='huge.png' media-type='image/png'/>"
                    + "<item id='p' href='p.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine></package>");
            byte[] huge = new byte[4 * BookImporter.MIB + 1];
            System.arraycopy(fakePng(), 0, huge, 0, 12);
            entryBytes(zip, "huge.png", huge);
            entry(zip, "p.xhtml", "<html><body><p>大封面忽略</p></body></html>");
        }
        Book parsedHuge = BookImporter.read(oversized, "huge-cover.epub");
        assertNull(parsedHuge.cover);
        assertEquals("大封面忽略", parsedHuge.text);

        File goodCover = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(goodCover))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>");
            entry(zip, "book.opf", "<package><manifest>"
                    + "<item id='c' properties='cover-image' href='cover.png' media-type='image/png'/>"
                    + "<item id='p' href='p.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine></package>");
            entryBytes(zip, "cover.png", fakePng());
            entry(zip, "p.xhtml", "<html><body><p>坏封面忽略</p></body></html>");
        }
        byte[] corrupted = flipCentralDirCrc(Files.readAllBytes(goodCover.toPath()), "cover.png");
        Book parsedCorrupt = BookImporter.read(input(corrupted), "corrupt-cover.epub");
        assertNull(parsedCorrupt.cover);
        assertEquals("坏封面忽略", parsedCorrupt.text);

        assertNull(BookImporter.read(input("纯文本内容".getBytes(StandardCharsets.UTF_8)), "note.txt").cover);
    }

    @Test public void ignoresGenericWikisourceSiteLogoCover() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OPS/content.opf'/></rootfiles></container>");
            entry(zip, "OPS/content.opf", "<package><metadata><meta name='cover' content='title'/></metadata>"
                    + "<manifest><item id='title' href='title.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='logo' href='images/Wikisource-logo.svg.png' media-type='image/png'/>"
                    + "<item id='p' href='c0.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='title'/><itemref idref='p'/></spine></package>");
            entry(zip, "OPS/title.xhtml", "<html><body><img alt='Wikisource logo' "
                    + "src='images/Wikisource-logo.svg.png'/></body></html>");
            entryBytes(zip, "OPS/images/Wikisource-logo.svg.png", fakePng());
            entry(zip, "OPS/c0.xhtml", "<html><body><p>荷塘月色正文</p></body></html>");
        }
        Book book = BookImporter.read(file, "wikisource.epub");
        assertNull(book.cover);
        assertEquals("荷塘月色正文", book.text);
    }
}
