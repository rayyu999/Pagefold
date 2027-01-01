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

    @Test public void parsesEpub3NavWithIntraFileFragmentsAndIgnoresLandmarks() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>");
            entry(zip, "OEBPS/content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>合订本</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='nav' properties='nav' href='nav.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='body' href='all.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='body'/></spine></package>");
            entry(zip, "OEBPS/nav.xhtml", "<html xmlns:epub='http://www.idpf.org/2007/ops'><body>"
                    + "<nav epub:type='toc'><ol>"
                    + "<li><a href='all.xhtml#ch1'>第一章 起步</a></li>"
                    + "<li><a href='all.xhtml#ch2'>第二章 深化</a></li>"
                    + "<li><a href='all.xhtml#%E8%B5%B4%E7%BE%8E%E6%95%A3%E8%AE%B0'>赴美散记</a></li>"
                    + "</ol></nav>"
                    + "<nav epub:type='landmarks'><ol>"
                    + "<li><a href='all.xhtml#landmark'>不应该进入目录</a></li>"
                    + "</ol></nav></body></html>");
            entry(zip, "OEBPS/all.xhtml", "<html><body>"
                    + "<p>扉页说明</p>"
                    + "<h2 id='ch1'>第一章 起步</h2><p>第一段正文。</p>"
                    + "<h2 id='ch2'>第二章 深化</h2><p>第二段正文。</p>"
                    + "<h2 id='赴美散记'>赴美散记</h2><p id='landmark'>第三段正文。</p>"
                    + "</body></html>");
        }
        Book book = BookImporter.read(file, "epub3-nav.epub");
        assertEquals(4, book.chapters.size());
        assertEquals(0, book.chapters.get(0).start);
        assertEquals("第一章 起步", book.chapters.get(1).title);
        assertTrue(book.text.substring(book.chapters.get(1).start).startsWith("第一章 起步"));
        assertEquals("第二章 深化", book.chapters.get(2).title);
        assertTrue(book.text.substring(book.chapters.get(2).start).startsWith("第二章 深化"));
        assertEquals("赴美散记", book.chapters.get(3).title);
        assertTrue(book.text.substring(book.chapters.get(3).start).startsWith("赴美散记"));
        for (Book.Chapter ch : book.chapters) assertNotEquals("不应该进入目录", ch.title);

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        book.write(buf);
        Book roundTrip = Book.read(book.id, new ByteArrayInputStream(buf.toByteArray()), true);
        assertEquals(4, roundTrip.chapters.size());
        assertEquals(book.chapters.get(3).start, roundTrip.chapters.get(3).start);
        assertEquals(book.chapters.get(3).title, roundTrip.chapters.get(3).title);
    }

    @Test public void parsesEpub2NcxNestedNavPointsAndFallsBackOnBrokenToc() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>");
            entry(zip, "content.opf", "<package><metadata><dc:title>文集</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='ncx' href='toc.ncx' media-type='application/x-dtbncx+xml'/>"
                    + "<item id='c1' href='ch001.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine toc='ncx'><itemref idref='c1'/></spine></package>");
            entry(zip, "toc.ncx", "<ncx><navMap>"
                    + "<navPoint id='p1' playOrder='1'>"
                    + "<navLabel><text>1994</text></navLabel><content src='ch001.xhtml#part1'/>"
                    + "<navPoint id='p2' playOrder='2'>"
                    + "<navLabel><text>考察散记</text></navLabel><content src='ch001.xhtml#sec1'/>"
                    + "</navPoint></navPoint></navMap></ncx>");
            entry(zip, "ch001.xhtml", "<html><body>"
                    + "<section id='part1'><h1>1994</h1><p>开年序曲。</p>"
                    + "<section id='sec1'><h2>考察散记</h2><p>行程记录。</p></section>"
                    + "</section></body></html>");
        }
        Book book = BookImporter.read(file, "nested-ncx.epub");
        assertEquals(2, book.chapters.size());
        assertEquals("1994", book.chapters.get(0).title);
        assertEquals(0, book.chapters.get(0).start);
        assertEquals(0, book.chapters.get(0).level);
        assertEquals("考察散记", book.chapters.get(1).title);
        assertEquals(1, book.chapters.get(1).level);
        assertTrue(book.chapters.get(1).start > 0);
        assertTrue(book.text.substring(book.chapters.get(1).start).startsWith("考察散记"));

        File broken = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(broken))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>");
            entry(zip, "content.opf", "<package><manifest>"
                    + "<item id='ncx' href='missing.ncx' media-type='application/x-dtbncx+xml'/>"
                    + "<item id='a' href='a.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='b' href='b.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine toc='ncx'><itemref idref='a'/><itemref idref='b'/></spine></package>");
            entry(zip, "a.xhtml", "<html><body><h1>上篇</h1><p>内容一</p></body></html>");
            entry(zip, "b.xhtml", "<html><body><h1>下篇</h1><p>内容二</p></body></html>");
        }
        Book fallback = BookImporter.read(broken, "broken-toc.epub");
        assertEquals(2, fallback.chapters.size());
        assertEquals("上篇", fallback.chapters.get(0).title);
        assertEquals("下篇", fallback.chapters.get(1).title);
    }

    @Test public void singleFileEpubWithoutTocFallsBackToTextChapterDetection() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>");
            entry(zip, "book.opf", "<package><manifest>"
                    + "<item id='p' href='single.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='p'/></spine></package>");
            entry(zip, "single.xhtml", "<html><body>"
                    + "<p>第一章 出发</p><p>天色渐明。</p>"
                    + "<p>第二章 归途</p><p>暮色四合。</p>"
                    + "</body></html>");
        }
        Book book = BookImporter.read(file, "single.epub");
        assertEquals(2, book.chapters.size());
        assertEquals("第一章 出发", book.chapters.get(0).title);
        assertEquals("第二章 归途", book.chapters.get(1).title);
        assertTrue(book.text.substring(book.chapters.get(1).start).startsWith("第二章 归途"));
    }

    @Test public void detectsClassicalChineseEnglishAndAvoidsProseFalsePositives() throws Exception {
        Book lunyu = BookImporter.plain("l", "论语", "", "卷一　学而第一\n子曰。\n卷二　八佾第三\n孔子谓。");
        assertEquals(2, lunyu.chapters.size());
        assertEquals("卷一　学而第一", lunyu.chapters.get(0).title);
        assertEquals("卷二　八佾第三", lunyu.chapters.get(1).title);

        Book tiangong = BookImporter.plain("t", "天工开物", "", "上篇·乃粒\n稻宜。\n中篇·陶埏\n瓦。");
        assertEquals(2, tiangong.chapters.size());
        assertEquals("上篇·乃粒", tiangong.chapters.get(0).title);
        assertEquals("中篇·陶埏", tiangong.chapters.get(1).title);

        Book lectures = BookImporter.plain("k", "写作课", "", "第一讲 序\n正文一。\n第二讲 文\n正文二。");
        assertEquals(2, lectures.chapters.size());
        assertEquals("第一讲 序", lectures.chapters.get(0).title);
        assertEquals("第二讲 文", lectures.chapters.get(1).title);

        Book yantie = BookImporter.plain("y", "盐铁论", "", "本议第一\n正文一。\n力耕第二\n正文二。");
        assertEquals(2, yantie.chapters.size());
        assertEquals("本议第一", yantie.chapters.get(0).title);
        assertEquals("力耕第二", yantie.chapters.get(1).title);

        Book trad = BookImporter.plain("tr", "筆記", "", "第一節 晨\n文字。\n後記\n尾声。");
        assertEquals(2, trad.chapters.size());
        assertEquals("第一節 晨", trad.chapters.get(0).title);
        assertEquals("後記", trad.chapters.get(1).title);

        Book eng = BookImporter.plain("en", "Notes", "", "Chapter 1: Dawn\nHello.\nEpilogue\nBye.");
        assertEquals(2, eng.chapters.size());
        assertEquals("Chapter 1: Dawn", eng.chapters.get(0).title);
        assertEquals("Epilogue", eng.chapters.get(1).title);

        Book prose = BookImporter.plain("p", "随笔", "", "上卷写了三件事。\n他是天下第一\n普通一段话。");
        assertEquals(1, prose.chapters.size());
        assertEquals("随笔", prose.chapters.get(0).title);
    }

    @Test public void calibreSplitEpubWithStubNavPrefersNcxAndMergesContinuationChunks() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>");
            entry(zip, "content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>彼得·林奇的成功投资</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='nav' properties='nav' href='nav.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='ncx' href='toc.ncx' media-type='application/x-dtbncx+xml'/>"
                    + "<item id='s0' href='split_000.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s1' href='split_001.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s2' href='split_002.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s3' href='split_003.html' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine toc='ncx'>"
                    + "<itemref idref='s0'/><itemref idref='s1'/><itemref idref='s2'/><itemref idref='s3'/>"
                    + "</spine></package>");
            // Stub nav with only 1 book-title entry should not shadow the full NCX.
            entry(zip, "nav.xhtml", "<html xmlns:epub='http://www.idpf.org/2007/ops'><body>"
                    + "<nav epub:type='toc'><ol><li><a href='split_000.html'>彼得·林奇的成功投资</a></li></ol></nav></body></html>");
            entry(zip, "toc.ncx", "<ncx><navMap>"
                    + "<navPoint id='n1'><navLabel><text>译者序</text></navLabel><content src='split_000.html'/></navPoint>"
                    + "<navPoint id='n2'><navLabel><text>第1章 成为选股者</text></navLabel><content src='split_001.html'/></navPoint>"
                    + "<navPoint id='n3'><navLabel><text>第2章 华尔街的蠢话</text></navLabel><content src='split_003.html'/></navPoint>"
                    + "</navMap></ncx>");
            entry(zip, "split_000.html", "<html><head><title>彼得·林奇的成功投资</title></head><body><p>译者序正文。</p></body></html>");
            entry(zip, "split_001.html", "<html><head><title>彼得·林奇的成功投资</title></head><body><p>第一章前半段。</p></body></html>");
            // Un-indexed Calibre continuation chunk for chapter 1: no heading, book title in <title>.
            entry(zip, "split_002.html", "<html><head><title>彼得·林奇的成功投资</title></head><body><p>第一章后半段续页。</p></body></html>");
            entry(zip, "split_003.html", "<html><head><title>彼得·林奇的成功投资</title></head><body><p>第二章正文。</p></body></html>");
        }
        Book book = BookImporter.read(file, "lynch.epub");
        assertEquals(3, book.chapters.size());
        assertEquals("译者序", book.chapters.get(0).title);
        assertEquals("第1章 成为选股者", book.chapters.get(1).title);
        assertEquals("第2章 华尔街的蠢话", book.chapters.get(2).title);
        assertTrue(book.text.contains("第一章后半段续页。"));
        assertTrue(book.chapters.get(1).start < book.text.indexOf("第一章后半段续页。"));
        assertTrue(book.text.indexOf("第一章后半段续页。") < book.chapters.get(2).start);
    }

    @Test public void epubWithRepeatedBookTitlePagesAndInlineTocRepairsRealChapters() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='content.opf'/></rootfiles></container>");
            entry(zip, "content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>彼得·林奇的成功投资</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='s0' href='p0.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s1' href='p1.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s2' href='p2.html' media-type='application/xhtml+xml'/>"
                    + "<item id='s3' href='p3.html' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine>"
                    + "<itemref idref='s0'/><itemref idref='s1'/><itemref idref='s2'/><itemref idref='s3'/>"
                    + "</spine></package>");
            // Inline TOC page followed by chapters using <p> tags and repeated <h1> book title.
            entry(zip, "p0.html", "<html><head><title>彼得·林奇的成功投资</title></head><body>"
                    + "<h1>彼得·林奇的成功投资</h1>"
                    + "<p>目录</p><p>译者序</p><p>第1章 成为选股者</p><p>第2章 华尔街的蠢话</p><p>第3章 这是赌博吗</p>"
                    + "</body></html>");
            entry(zip, "p1.html", "<html><head><title>彼得·林奇的成功投资</title></head><body>"
                    + "<h1>彼得·林奇的成功投资</h1><p>译者序</p><p>这是译者序的正文内容。</p></body></html>");
            entry(zip, "p2.html", "<html><head><title>彼得·林奇的成功投资</title></head><body>"
                    + "<p>第1章 成为选股者</p><p>选股并不神秘。</p>"
                    + "<p>第2章 华尔街的蠢话</p><p>不要盲从专家。</p></body></html>");
            entry(zip, "p3.html", "<html><head><title>彼得·林奇的成功投资</title></head><body>"
                    + "<p>第3章 这是赌博吗</p><p>投资不同于赌博。</p></body></html>");
        }
        Book book = BookImporter.read(file, "lynch-notoc.epub");
        assertFalse(BookImporter.hasDegenerateChapters(book.chapters, book.title));
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (Book.Chapter ch : book.chapters) titles.add(ch.title);
        assertTrue(titles.contains("译者序"));
        assertTrue(titles.contains("第1章 成为选股者"));
        assertTrue(titles.contains("第2章 华尔街的蠢话"));
        assertTrue(titles.contains("第3章 这是赌博吗"));
        // Inline TOC block should not create duplicate empty chapters.
        assertEquals(1, java.util.Collections.frequency(titles, "第1章 成为选股者"));
        assertEquals(1, java.util.Collections.frequency(titles, "第2章 华尔街的蠢话"));
        assertEquals(1, java.util.Collections.frequency(titles, "第3章 这是赌博吗"));
    }

    @Test public void detectsAndRepairsDegenerateSavedChaptersWithoutTouchingNormalBooks() throws Exception {
        String text = "译者序\n先说几句。\n\n第1章 成为选股者\n正文一。\n\n第2章 华尔街的蠢话\n正文二。";
        java.util.List<Book.Chapter> broken = java.util.Arrays.asList(
                new Book.Chapter("彼得·林奇的成功投资", 0),
                new Book.Chapter("彼得·林奇的成功投资", text.indexOf("第1章")),
                new Book.Chapter("彼得·林奇的成功投资", text.indexOf("第2章")));
        assertTrue(BookImporter.hasDegenerateChapters(broken, "彼得·林奇的成功投资"));
        java.util.List<Book.Chapter> repaired = BookImporter.repairChapters(text, "彼得·林奇的成功投资", broken);
        assertNotNull(repaired);
        assertEquals(3, repaired.size());
        assertEquals("译者序", repaired.get(0).title);
        assertEquals("第1章 成为选股者", repaired.get(1).title);
        assertEquals("第2章 华尔街的蠢话", repaired.get(2).title);
        assertFalse(BookImporter.hasDegenerateChapters(repaired, "彼得·林奇的成功投资"));

        // Non-standard essay titles at existing chapter starts still get relabeled from first line.
        String essays = "价值投资的起点\n这是第一篇正文。\n\n如何看懂财报\n这是第二篇正文。";
        java.util.List<Book.Chapter> essayBroken = java.util.Arrays.asList(
                new Book.Chapter("彼得·林奇的成功投资", 0),
                new Book.Chapter("彼得·林奇的成功投资", essays.indexOf("如何看懂财报")));
        java.util.List<Book.Chapter> relabeled = BookImporter.repairChapters(essays, "彼得·林奇的成功投资", essayBroken);
        assertNotNull(relabeled);
        assertEquals("价值投资的起点", relabeled.get(0).title);
        assertEquals("如何看懂财报", relabeled.get(1).title);
    }

    @Test public void headingRegexNeverCrossesNewlinesAndSkipsInterleavedInlineToc() throws Exception {
        String text = "目录\n"
                + "推荐序 阅读林奇28年\n"
                + "致谢\n"
                + "译者序\n"
                + "引言 爱尔兰之行的启示\n"
                + "一些让我心烦意乱的小事\n"
                + "10月股市暴跌的教训\n"
                + "第1章 成为选股者\n"
                + "随机漫步理论反思\n"
                + "第2章 专业投资者的劣势\n\n"
                + "推荐序 阅读林奇28年\n"
                + "能为这本投资经典再版作序，是我莫大的荣幸，这也是很多人读过的第一本价值投资启蒙书。\n\n"
                + "译者序\n"
                + "本书出版后不久，作者接到一个来自奥马哈的电话，巴菲特想引用书中的一句话。\n\n"
                + "第1章 成为选股者\n"
                + "选股根本没有什么祖传秘诀，业余投资者在日常生活中就能发现许多优秀公司。\n\n"
                + "第2章 专业投资者的劣势\n"
                + "机构投资者受到诸多条条框框的限制，反而不如个人投资者灵活自由。";
        java.util.List<Book.Chapter> chapters = BookImporter.detectChapters(text, "彼得·林奇的成功投资");
        for (Book.Chapter ch : chapters) {
            assertFalse("heading must not cross newline: " + ch.title, ch.title.contains("\n"));
            assertFalse("heading must not merge next line: " + ch.title,
                    ch.title.contains("致谢") && ch.title.contains("推荐序"));
        }
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (Book.Chapter ch : chapters) titles.add(ch.title);
        assertTrue(titles.contains("推荐序 阅读林奇28年"));
        assertTrue(titles.contains("译者序"));
        assertTrue(titles.contains("第1章 成为选股者"));
        assertTrue(titles.contains("第2章 专业投资者的劣势"));
        assertEquals(1, java.util.Collections.frequency(titles, "第1章 成为选股者"));
        assertEquals(1, java.util.Collections.frequency(titles, "第2章 专业投资者的劣势"));
        int ch1Start = chapters.get(titles.indexOf("第1章 成为选股者")).start;
        assertTrue(text.substring(ch1Start).contains("选股根本没有什么祖传秘诀"));
    }

    @Test public void preservesEpub3NavNestingLevelsAndMatchesCommaChapterTitles() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>");
            entry(zip, "OEBPS/content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>投资笔记</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='nav' properties='nav' href='nav.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='body' href='book.xhtml' media-type='application/xhtml+xml'/>"
                    + "</manifest><spine><itemref idref='body'/></spine></package>");
            entry(zip, "OEBPS/nav.xhtml", "<html xmlns:epub='http://www.idpf.org/2007/ops'><body>"
                    + "<nav epub:type='toc'><ol>"
                    + "<li><a href='book.xhtml#p1'>第一部分 准备</a>"
                    + "<ol><li><a href='book.xhtml#c1'>第1章 选股</a>"
                    + "<ol><li><a href='book.xhtml#s1'>1.1 观察生活</a></li></ol>"
                    + "</li></ol></li>"
                    + "</ol></nav></body></html>");
            entry(zip, "OEBPS/book.xhtml", "<html><body>"
                    + "<h1 id='p1'>第一部分 准备</h1><p>开篇。</p>"
                    + "<h2 id='c1'>第1章 选股</h2><p>正文一。</p>"
                    + "<h3 id='s1'>1.1 观察生活</h3><p>正文二。</p>"
                    + "</body></html>");
        }
        Book epub = BookImporter.read(file, "nested-nav.epub");
        assertEquals(3, epub.chapters.size());
        assertEquals(0, epub.chapters.get(0).level);
        assertEquals(1, epub.chapters.get(1).level);
        assertEquals(2, epub.chapters.get(2).level);

        String txt = "第9章 我避而不买的股票\n远离热门股。\n\n"
                + "第10章 收益，收益，还是收益\n盈利决定长期股价。\n"
                + "第一章讲到，股市短期像投票机\n"
                + "第10章 收益，收益，还是收益。\n\n"
                + "第11章 下单之前沉思两分钟\n先讲清逻辑。";
        Book book = BookImporter.plain("lynch", "彼得·林奇的成功投资", "", txt);
        assertEquals(3, book.chapters.size());
        assertEquals("第9章 我避而不买的股票", book.chapters.get(0).title);
        assertEquals("第10章 收益，收益，还是收益", book.chapters.get(1).title);
        assertEquals("第11章 下单之前沉思两分钟", book.chapters.get(2).title);

        assertTrue(PageView.shouldIndentParagraph("正文段落开头。", 0, 7));
        assertTrue(PageView.shouldIndentParagraph("“慢慢走，”他说。", 0, 9));
        assertFalse(PageView.shouldIndentParagraph("　　已经缩进的段落。", 0, 10));
        assertFalse(PageView.shouldIndentParagraph("· 列表项", 0, 5));
        assertFalse(PageView.shouldIndentParagraph("第10章 收益，收益，还是收益", 0, 14));
        assertFalse(PageView.shouldIndentParagraph(String.valueOf(Book.IMAGE_MARK), 0, 1));
    }

    private static byte[] pngWithSize(int w, int h) {
        return new byte[]{
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A,
                0, 0, 0, 13, 'I', 'H', 'D', 'R',
                (byte) (w >> 24), (byte) (w >> 16), (byte) (w >> 8), (byte) w,
                (byte) (h >> 24), (byte) (h >> 16), (byte) (h >> 8), (byte) h,
                8, 2, 0, 0, 0
        };
    }

    private static byte[] jpegWithSize(int w, int h) {
        return new byte[]{
                (byte) 0xFF, (byte) 0xD8,
                (byte) 0xFF, (byte) 0xC0, 0x00, 0x11, 0x08,
                (byte) (h >> 8), (byte) h, (byte) (w >> 8), (byte) w,
                0x03, 0x01, 0x11, 0x00, 0x02, 0x11, 0x01, 0x03, 0x11, 0x01,
                (byte) 0xFF, (byte) 0xD9
        };
    }

    @Test public void extractsInlineEpubImagesWithDimensionsAndPersistsInV3Format() throws Exception {
        byte[] chartPng = pngWithSize(320, 180);
        byte[] photoJpg = jpegWithSize(640, 400);
        byte[] tinyIcon = pngWithSize(16, 16);
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>");
            entry(zip, "OEBPS/content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>图表实测</dc:title></metadata>"
                    + "<manifest>"
                    + "<item id='c1' href='text/ch1.xhtml' media-type='application/xhtml+xml'/>"
                    + "<item id='i1' href='images/chart.png' media-type='image/png'/>"
                    + "<item id='i2' href='images/photo.jpg' media-type='image/jpeg'/>"
                    + "<item id='i3' href='images/dot.png' media-type='image/png'/>"
                    + "</manifest><spine><itemref idref='c1'/></spine></package>");
            entry(zip, "OEBPS/text/ch1.xhtml", "<html><body>"
                    + "<h1>第6章 收益曲线</h1>"
                    + "<p>先看下面这张图：</p>"
                    + "<p><img src='../images/dot.png'/><img src='../images/chart.png'/></p>"
                    + "<p>图6-1 长期收益走势</p>"
                    + "<svg xmlns:xlink='http://www.w3.org/1999/xlink'><image xlink:href='../images/photo.jpg'/></svg>"
                    + "<p>图6-2 周期对比</p>"
                    + "</body></html>");
            entryBytes(zip, "OEBPS/images/chart.png", chartPng);
            entryBytes(zip, "OEBPS/images/photo.jpg", photoJpg);
            entryBytes(zip, "OEBPS/images/dot.png", tinyIcon);
        }
        Book book = BookImporter.read(file, "charts.epub");
        assertEquals(2, book.images.size());
        Book.Image first = book.images.get(0);
        Book.Image second = book.images.get(1);
        assertEquals(320, first.width);
        assertEquals(180, first.height);
        assertEquals(Book.IMAGE_MARK, book.text.charAt(first.offset));
        assertTrue(first.name.endsWith(".png"));
        assertArrayEquals(chartPng, first.bytes);

        assertEquals(640, second.width);
        assertEquals(400, second.height);
        assertEquals(Book.IMAGE_MARK, book.text.charAt(second.offset));
        assertTrue(second.name.endsWith(".jpg"));
        assertArrayEquals(photoJpg, second.bytes);
        assertTrue(first.offset < book.text.indexOf("图6-1 长期收益走势"));
        assertTrue(book.text.indexOf("图6-1 长期收益走势") < second.offset);
        assertTrue(second.offset < book.text.indexOf("图6-2 周期对比"));

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        book.write(buf);
        Book copy = Book.read(book.id, new ByteArrayInputStream(buf.toByteArray()), true);
        assertEquals(2, copy.images.size());
        assertEquals(first.name, copy.images.get(0).name);
        assertEquals(first.offset, copy.images.get(0).offset);
        assertEquals(320, copy.images.get(0).width);
        assertEquals(180, copy.images.get(0).height);
        assertEquals(second.offset, copy.images.get(1).offset);
    }

    @Test public void extractsEpubInlineSubheadingsPersistsV4AndDetectsHeuristicSubheadings() throws Exception {
        File file = dir.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            entry(zip, "META-INF/container.xml",
                    "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>");
            entry(zip, "OEBPS/content.opf", "<package><metadata xmlns:dc='urn:dc'><dc:title>彼得·林奇的成功投资</dc:title></metadata>"
                    + "<manifest><item id='c1' href='ch6.xhtml' media-type='application/xhtml+xml'/></manifest>"
                    + "<spine><itemref idref='c1'/></spine></package>");
            entry(zip, "OEBPS/ch6.xhtml", "<html><body>"
                    + "<h1>第6章 寻找10倍股</h1>"
                    + "<p>经常出现的一种情况是，当投资者正在努力挑选一只好股票时，一只好股票也在努力地挑选投资者。</p>"
                    + "<h2>溃疡药背后隐藏的10倍股</h2>"
                    + "<p>你可能想象不到在自己的一生中会遇到多少次这样的机会，只要平时多留心身边的产品。</p>"
                    + "<p><strong>十倍股就在商场里</strong></p>"
                    + "<p>逛街和日常消费往往比华尔街的研究报告更早发出信号。</p>"
                    + "</body></html>");
        }
        Book book = BookImporter.read(file, "subheadings.epub");
        assertEquals("第6章 寻找10倍股", book.chapters.get(0).title);
        int sub1 = book.text.indexOf("溃疡药背后隐藏的10倍股");
        int sub2 = book.text.indexOf("十倍股就在商场里");
        assertTrue(sub1 > 0);
        assertTrue(sub2 > sub1);
        assertTrue(book.isSubheadingAt(sub1));
        assertTrue(book.isSubheadingAt(sub2));

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        book.write(buf);
        Book copy = Book.read(book.id, new ByteArrayInputStream(buf.toByteArray()), true);
        assertTrue(copy.isSubheadingAt(sub1));
        assertTrue(copy.isSubheadingAt(sub2));

        // Heuristic fallback for legacy cached v1-v3 books without stored subheadings.
        String sample = "经常出现的一种情况是，一只好股票也在挑选投资者。\n"
                + "溃疡药背后隐藏的10倍股\n"
                + "你可能想象不到在自己的一生中会遇到多少次这样的投资机会。\n"
                + "“真的吗？”他问道。\n"
                + "图6-1 长期盈利曲线\n"
                + "短行一\n短行二\n短行三";
        int p0 = 0, p0e = sample.indexOf('\n');
        int h1 = p0e + 1, h1e = sample.indexOf('\n', h1);
        int p1 = h1e + 1, p1e = sample.indexOf('\n', p1);
        int d1 = p1e + 1, d1e = sample.indexOf('\n', d1);
        int c1 = d1e + 1, c1e = sample.indexOf('\n', c1);
        int l1 = c1e + 1, l1e = sample.indexOf('\n', l1);
        int l2 = l1e + 1, l2e = sample.indexOf('\n', l2);
        assertTrue(PageView.looksLikeSubheading(sample, h1, h1e, p0, p0e, false, false, p1, p1e));
        assertFalse(PageView.looksLikeSubheading(sample, d1, d1e, p1, p1e, false, false, p1, p1e));
        assertFalse(PageView.looksLikeSubheading(sample, c1, c1e, d1, d1e, false, false, p1, p1e));
        assertTrue(PageView.isCaptionLine(sample, c1, c1e, false));
        assertFalse(PageView.looksLikeSubheading(sample, l1, l1e, c1, c1e, false, false, l2, l2e));
    }
}
