package app.pagefold;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

public class BookSourcesTest {
    private static final String BASE = "https://library.example:9443/catalog/index";
    private static final String GET = "http://opds-spec.org/acquisition";
    private static final String FEED = "<feed xmlns='http://www.w3.org/2005/Atom'>";
    private final Opds source = new Opds("书房", BASE, true);

    private static String link(String rel, String path) {
        return "<link rel='" + GET + rel + "' type='application/epub+zip' href='" + path + "'/>";
    }

    private static String entry(String links) {
        return "<entry><id>urn:book:1</id><title>彼得·林奇的成功投资（典藏版）</title>"
                + "<author><name>彼得·林奇</name></author>" + links + "</entry>";
    }

    @Test public void searchesLocalFinanceTitlesByTopicAndAuthorAndPinsFiles() throws Exception {
        String xml = new String(Files.readAllBytes(Paths.get("src/main/assets/open-books.xml")), "UTF-8");
        OnlineBooks.Entry book = Opds.builtin(xml, "李笑来").get(0);
        assertEquals("定投改变命运（第三版）", book.title);
        assertEquals("8dbd94efae5f2e3278375414513e73edce64b08b", book.blob);
        assertEquals(14156748L, book.size);
        assertTrue(book.url().endsWith("/OnRegularInvesting_cn.epub"));
        assertTrue(Opds.builtin(xml, "投资").stream().anyMatch(b -> b.key.equals(book.key)));
        assertEquals(1, Opds.builtin(xml, "任正非").size());
        assertEquals(0, Opds.builtin(xml, "三体").size());
        assertEquals(0, book.firstPage(BookImporter.plain("id", "书", "", "关于我们\n第一章 此处")));
    }

    @Test public void restrictsServersAndSearchSubstitution() {
        for (String url : new String[]{"http://host.com", "https://user:pass@host.com/opds",
                "https://{searchTerms}.example", "https://example.com/#test", "file:///tmp/book",
                "https://host:99999/", "https://test.example\\@host/opds", "https://host/{bad}"}) {
            assertThrows(url, IllegalArgumentException.class, () -> new Opds("库", url, true));
        }
        Opds search = new Opds("书房", BASE + "?q={searchTerms}", true);
        assertEquals(BASE + "?q=%E4%B9%A6%20%26a%3D1%23%2F", search.start("书 &a=1#/"));
    }

    @Test public void followsOnlySameOriginSearchAndOpenSearchTemplates() throws Exception {
        String root = FEED + "<link rel='search' type='application/opensearchdescription+xml'"
                + " href='../description.xml'/></feed>";
        Opds.Page page = source.parse(BASE, root, "a/b", true);
        assertEquals("https://library.example:9443/description.xml", page.description);
        String desc = "<OpenSearchDescription><Url type='text/html' template='/?q={searchTerms}'/>"
                + "<Url type='application/atom+xml;profile=opds-catalog' template='find/{searchTerms}'/>"
                + "</OpenSearchDescription>";
        assertEquals("https://library.example:9443/find/a%2Fb", source.describe(page.description, desc, "a/b"));
        assertThrows(IOException.class, () -> source.describe(BASE, desc.replace("find/", "//evil.net/"), "q"));
        String direct = FEED + "<link rel='search' type='application/atom+xml' href='/opds/{searchTerms}'/></feed>";
        assertEquals("https://library.example:9443/opds/a%2Fb", source.parse(BASE, direct, "a/b", true).search);
        assertNull(source.parse(BASE, direct, "a/b", false).search);
    }

    @Test public void matchesTitlesAndAuthorsAndResolvesRelativeLinksAndPaging() throws Exception {
        String xml = FEED + "<link rel='next' href='?page=2'/>"
                + entry(link("/open-access", "books/1.epub")) + entry(link("", "/mirror")) + "</feed>";
        Opds.Page page = source.parse(BASE, xml, "《彼得林奇的成功投资》", true);
        assertEquals(BASE + "?page=2", page.next);
        assertEquals(1, page.books.size());
        OnlineBooks.Entry item = page.books.get(0);
        assertEquals("彼得·林奇", item.author);
        assertEquals("书房", item.source());
        assertEquals("https://library.example:9443/catalog/books/1.epub", item.url());
        assertEquals(item.key, source.parse(BASE, xml, "彼得 林奇", true).books.get(0).key);
        assertTrue(source.parse(BASE, xml, "三体", true).books.isEmpty());
        Opds other = new Opds("另一书房", BASE + "2", true);
        assertNotEquals(item.key, other.parse(BASE + "2", xml, "林奇", true).books.get(0).key);
        assertFalse(item.key.contains("library.example"));
    }

    @Test public void retainsAllMatchesFromOneCatalogForLocalPaging() throws Exception {
        StringBuilder xml = new StringBuilder(FEED);
        for (int i = 0; i < 51; i++) {
            xml.append(entry(link("", i + ".epub")).replace("urn:book:1", "urn:book:" + i));
        }
        Opds.Page page = source.parse(BASE, xml.append("</feed>").toString(), "林奇", true);
        assertEquals(51, page.books.size());
        assertTrue(page.books.get(50).url().endsWith("/50.epub"));
        assertNull(page.next);
    }

    @Test public void keepsValidAtomSearchAndDescriptionWhenAlternativesFollow() throws Exception {
        String xml = FEED + "<link rel='search' type='application/atom+xml;profile=opds-catalog' href='/a/{searchTerms}'/>"
                + "<link rel='search' type='application/opds+json' href='/json/{searchTerms}'/>"
                + "<link rel='search' type='application/atom+xml' href='//other.example/{searchTerms}'/>"
                + "<link rel='search' type='application/opensearchdescription+xml' href='os.xml'/>"
                + "<link rel='search' type='application/opensearchdescription+xml' href='http://other.example/os'/>"
                + "</feed>";
        Opds.Page page = source.parse(BASE, xml, "abc", true);
        assertEquals("https://library.example:9443/a/abc", page.search);
        assertEquals("https://library.example:9443/catalog/os.xml", page.description);
        assertNull(source.parse(BASE, FEED + "<link rel='search' type='application/json'"
                + " href='/json/{searchTerms}'/></feed>", "abc", true).search);
    }

    @Test public void expandsOpenSearchWithoutSendingOptionalParameters() throws Exception {
        String desc = "<OpenSearchDescription><Url type='application/atom+xml'"
                + " template='find?lang={language?}&amp;q={searchTerms}&amp;page={startPage?}&amp;n=20'/>"
                + "</OpenSearchDescription>";
        assertEquals("https://library.example:9443/catalog/find?q=a%2Fb&n=20",
                source.describe(BASE, desc, "a/b"));
        assertThrows(IOException.class, () -> source.describe(BASE, desc.replace("{language?}", "{unknown}"), "q"));
        assertThrows(IOException.class, () -> source.describe(BASE, desc.replace("find?", "//other.example/?"), "q"));
    }

    @Test public void resolvesInheritedXmlBaseWithoutLeavingLibrary() throws Exception {
        String xml = "<feed xml:base='/public/'><link rel='next' href='next'/>"
                + entry(link("", "1.epub").replace("<link ", "<link xml:base='files/' "))
                .replace("<entry>", "<entry xml:base='shelf/'>") + "</feed>";
        Opds.Page page = source.parse(BASE, xml, "林奇", true);
        assertEquals("https://library.example:9443/public/next", page.next);
        assertEquals("https://library.example:9443/public/shelf/files/1.epub", page.books.get(0).url());
        Opds.Page offsite = source.parse(BASE, xml.replace("/public/", "//other.example/"), "林奇", true);
        assertNull(offsite.next);
        assertTrue(offsite.books.isEmpty());
    }

    @Test public void excludesUnsafeDownloadsAndIndirectAcquisition() throws Exception {
        String bad = link("/sample", "sample") + link("/buy", "purchase") + link("/borrow", "loan")
                + link("", "//evil.example/book") + link("", "https://library.example/book")
                + link("", "file:///tmp/book") + link("", "http://library.example:9443/file")
                + link("", "/book").replace("application/epub+zip", "text/html")
                + link("", "/drm").replace("/>", "><opds:indirectAcquisition type='x'/></link>");
        String page = FEED + "<link rel='next' href='https://evil.example/'/>" + entry(bad) + "</feed>";
        Opds.Page result = source.parse(BASE, page, "林奇", true);
        assertNull(result.next);
        assertTrue(result.books.isEmpty());
        assertThrows(IOException.class, () -> source.parse(BASE, "<html>login</html>", "q", true));
    }

    @Test public void persistsEnabledStateAndHandlesDamagedPreferences() {
        List<Opds> restored = Opds.decode(Opds.encode(Arrays.asList(source, new Opds("停用", BASE + "2", false))));
        assertEquals(BASE, restored.get(0).address);
        assertTrue(restored.get(0).enabled);
        assertFalse(restored.get(1).enabled);
        assertTrue(Opds.decode("bad").isEmpty());
    }

    @Test public void readsOnlyWeReadWorkLinksAndKeepsAuthor() throws Exception {
        String row = "<li class='wr_bookList_item'><a class='wr_bookList_item_link' href='/web/reader/abc123'></a>"
                + "<p class='wr_bookList_item_title'>三体全集（全三册）</p>"
                + "<p class='wr_bookList_item_author'><a>刘慈欣</a></p></li>";
        String bad = row.replace("/web/reader/abc123", "https://evil.example/web/reader/abc123");
        List<PlatformBooks.Item> items = PlatformBooks.parse("<ul>" + row + row + bad
                + row.replace("reader/abc123", "bookDetail/DEF234") + "</ul>");
        assertEquals(2, items.size());
        assertEquals("刘慈欣", items.get(0).author);
        assertEquals("https://weread.qq.com/web/reader/abc123", items.get(0).url);
        assertTrue(PlatformBooks.searchUrl("甲&x=1").endsWith("%E7%94%B2%26x%3D1"));
        assertTrue(PlatformBooks.parse("<div class='search_bookDetail_empty'>暂无书籍</div>").isEmpty());
        assertThrows(IOException.class, () -> PlatformBooks.parse("<html>login</html>"));
    }
}
