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
}
