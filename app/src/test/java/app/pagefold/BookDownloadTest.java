package app.pagefold;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BookDownloadTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static OnlineBooks.Entry wiki() throws IOException {
        return OnlineBooks.wiki("{\"query\":{\"search\":[{\"pageid\":1,\"ns\":0,\"title\":\"小书\"}]}}").books.get(0);
    }

    private static byte[] book() throws IOException {
        return book("application/epub+zip", "application/xhtml+xml");
    }

    private static byte[] book(String mime, String type) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("mimetype"));
            zip.write(mime.getBytes(StandardCharsets.US_ASCII));
            zip.putNextEntry(new ZipEntry("META-INF/container.xml"));
            zip.write("<container><rootfiles><rootfile full-path='a.opf'/></rootfiles></container>".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("a.opf"));
            zip.write(("<package><manifest><item id='a' href='a.xhtml' media-type='" + type + "'/>"
                    + "</manifest><spine><itemref idref='a'/></spine></package>").getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("a.xhtml"));
            zip.write("<html><body><h1>故乡</h1><p>小河。</p></body></html>".getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test public void rejectsMisleadingContainerType() throws Exception {
        byte[] zip = book("text/plain", "application/xhtml+xml");
        assertThrows(IOException.class, () -> new BookDownload().readEpub(
                new ByteArrayInputStream(zip), zip.length, wiki(), temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void rejectsNonHtmlContentWithAnHtmlSuffix() throws Exception {
        byte[] zip = book("application/epub+zip", "text/nothtml");
        assertThrows(IOException.class, () -> new BookDownload().readEpub(
                new ByteArrayInputStream(zip), zip.length, wiki(), temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void importsAnExportWithUnknownLengthAndDeletesTemporaryFiles() throws Exception {
        byte[] data = book();
        Book parsed = new BookDownload().readEpub(new ByteArrayInputStream(data), -1, wiki(), temp.getRoot());
        assertEquals("小书", parsed.title);
        assertTrue(parsed.text.contains("小河。"));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void rejectsDamagedOrTruncatedResponsesAndCleansUp() throws Exception {
        BookDownload client = new BookDownload();
        byte[] data = book();
        for (long length : new long[]{0, data.length - 1, data.length + 1, 32L * 1024 * 1024 + 1}) {
            assertThrows(IOException.class, () -> client.readEpub(new ByteArrayInputStream(data), length, wiki(), temp.getRoot()));
        }
        assertThrows(IOException.class, () -> client.readEpub(
                new ByteArrayInputStream("<html>登录</html>".getBytes(StandardCharsets.UTF_8)), -1, wiki(), temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void rejectsDifferentFileEvenAtExpectedSize() throws Exception {
        byte[] data = book();
        String index = "一\t一\t" + data.length + "\t1234567890123456789012345678901234567890\n";
        OnlineBooks.Entry item = OnlineBooks.catalog(new ByteArrayInputStream(index.getBytes(StandardCharsets.UTF_8)), "一").get(0);
        assertThrows(IOException.class, () -> new BookDownload().readEpub(
                new ByteArrayInputStream(data), data.length, item, temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void cancellationStopsAnInFlightStreamBeforeImport() throws Exception {
        BookDownload request = new BookDownload();
        InputStream input = new ByteArrayInputStream(book()) {
            @Override public synchronized int read(byte[] buffer, int start, int length) {
                request.cancel();
                return super.read(buffer, start, length);
            }
        };
        assertThrows(InterruptedIOException.class, () -> request.readEpub(input, -1, wiki(), temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }

    @Test public void validatesAndImportsPinnedShuTxtDownload() throws Exception {
        byte[] text = "第一章 乃粒\n五谷生之。".getBytes(StandardCharsets.UTF_8);
        java.security.MessageDigest sha1 = java.security.MessageDigest.getInstance("SHA-1");
        sha1.update(("blob " + text.length + "\0").getBytes(StandardCharsets.US_ASCII));
        sha1.update(text);
        StringBuilder blob = new StringBuilder();
        for (byte b : sha1.digest()) blob.append(Integer.toHexString(256 + (b & 255)).substring(1));

        String row = "天工开物\t天工開物\t宋應星\t天工开物.txt\t" + text.length + "\t" + blob + "\n";
        OnlineBooks.Entry entry = OnlineBooks.shuCatalog(
                new ByteArrayInputStream(row.getBytes(StandardCharsets.UTF_8)), "天工开物").get(0);
        Book parsed = new BookDownload().readEpub(
                new ByteArrayInputStream(text), text.length, entry, temp.getRoot());
        assertEquals("天工开物", parsed.title);
        assertEquals("宋應星", parsed.author);
        assertTrue(parsed.text.contains("五谷生之。"));
        assertEquals(0, temp.getRoot().list().length);

        byte[] tampered = "第一章 乃粒\n被篡改了。".getBytes(StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> new BookDownload().readEpub(
                new ByteArrayInputStream(tampered), text.length, entry, temp.getRoot()));

        OnlineBooks.Entry oversized = new OnlineBooks.Entry(OnlineBooks.Kind.SHU, "超限", "", "开源古籍库",
                entry.url(), "shu.big", 8L * BookImporter.MIB + 1, blob.toString());
        assertThrows(IOException.class, () -> new BookDownload().readEpub(
                new ByteArrayInputStream(text), 8L * BookImporter.MIB + 1, oversized, temp.getRoot()));
        assertEquals(0, temp.getRoot().list().length);
    }
}
