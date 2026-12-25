package app.pagefold;

import static org.junit.Assert.*;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;

public class OnlineBooksTest {
    private static List<OnlineBooks.Entry> catalog(String name) throws IOException {
        return OnlineBooks.catalog(new FileInputStream("src/main/assets/chuanshuo-index.txt"), name);
    }

    @Test public void matchesBothScriptsAndKeepsThePublishedFilename() throws Exception {
        assertEquals(1, catalog(" 《紅樓夢》 ").size());
        OnlineBooks.Entry dream = catalog("红楼").get(0);
        assertEquals("红楼梦", dream.title);
        assertEquals(1361441, dream.size);
        assertEquals("红楼梦", catalog("紅樓夢").get(0).title);
        assertEquals("西游记", catalog("西遊記").get(0).title);
        assertEquals("https://raw.githubusercontent.com/JINGBODAI/ChineseClassicaPublicBooks/"
                + "d7f74662e9fd2ca4f604efa71b9edc89f666e0bc/%E7%BA%A2%E6%A5%BC%E6%A2%A6.epub", dream.url());
        assertTrue(catalog("  ").isEmpty());
        assertTrue(catalog("书架上并没有这本书").isEmpty());
    }

    @Test public void ignoresOtherNamespacesDisambiguationAndDuplicateWikiPages() throws Exception {
        String json = "{\"continue\":{\"sroffset\":12},\"query\":{\"search\":["
                + "{\"pageid\":31,\"ns\":0,\"title\":\"红楼梦\"},"
                + "{\"pageid\":7,\"ns\":102,\"title\":\"作者:曹雪芹\"},"
                + "{\"pageid\":31,\"ns\":0,\"title\":\"紅樓夢\"},"
                + "{\"pageid\":27,\"ns\":0,\"title\":\"紅樓夢 (消歧義)\"}]}}";
        OnlineBooks.Page page = OnlineBooks.wiki(json);
        assertEquals(12, page.next);
        assertEquals(1, page.books.size());
        OnlineBooks.Entry wiki = page.books.get(0);
        assertEquals("红楼梦", wiki.title);
        assertNotEquals(catalog("红楼梦").get(0).key, wiki.key);
        assertEquals("https://ws-export.wmcloud.org/?lang=zh&page=%E7%BA%A2%E6%A5%BC%E6%A2%A6&format=epub", wiki.url());
        assertEquals(-1, OnlineBooks.wiki("{\"query\":{\"search\":[]}}").next);
    }

    @Test public void treatsBookNamesAsDataNotAsRequestParameters() throws Exception {
        URI search = new URI(OnlineBooks.searchUrl("书 &page=私有#片段", 12));
        assertEquals("zh.wikisource.org", search.getHost());
        assertNull(search.getFragment());
        assertTrue(search.getRawQuery().contains("%26page%3D"));
        assertTrue(search.getRawQuery().contains("sroffset=12"));
        OnlineBooks.Entry hit = OnlineBooks.wiki("{\"query\":{\"search\":[{\"ns\":0,\"pageid\":7,"
                + "\"title\":\"原文/上 &lang=en\"}]}}").books.get(0);
        assertFalse(hit.url().contains("&lang=en"));
        assertTrue(hit.url().contains("%2F"));
        assertEquals("ws-export.wmcloud.org", new URI(hit.url()).getHost());
    }

    @Test public void distinguishesFailureFromEmptyAndRejectsBadCatalogPaths() throws Exception {
        assertThrows(IOException.class, () -> OnlineBooks.wiki("{\"error\":{\"code\":\"ratelimited\"}}"));
        assertThrows(IOException.class, () -> OnlineBooks.wiki("<html>error</html>"));
        assertTrue(OnlineBooks.wiki("{\"query\":{\"search\":[]}}").books.isEmpty());
        String bad = "../bad\tbad\t8\t1234567890123456789012345678901234567890\n";
        assertThrows(IOException.class, () -> OnlineBooks.catalog(
                new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8)), "bad"));
    }

    @Test public void firstOpenSkipsKnownFrontMatterButPreservesTheOriginalChapters() throws Exception {
        OnlineBooks.Entry title = catalog("红楼梦").get(0);
        Book novel = new Book("id", "红楼梦", "", "关于我们\n目录\n第一回", Arrays.asList(
                new Book.Chapter("关于我们", 0), new Book.Chapter("目录", 5), new Book.Chapter("第一回", 8)));
        assertEquals(8, title.firstPage(novel));
        assertEquals(3, novel.chapters.size());
        OnlineBooks.Entry wiki = OnlineBooks.wiki("{\"query\":{\"search\":[{\"ns\":0,\"pageid\":1,"
                + "\"title\":\"荷塘月色\"}]}}").books.get(0);
        String cover = "荷塘月色\n以2026年12月24日从维基文库导出\n";
        Book essay = new Book("id", "荷塘月色", "", cover + "正文", Arrays.asList(
                new Book.Chapter("荷塘月色", 0), new Book.Chapter("荷塘月色", cover.length())));
        assertEquals(cover.length(), wiki.firstPage(essay));
        assertEquals(0, wiki.firstPage(BookImporter.plain("id", "诗", "", "一首诗")));
    }

    @Test public void parsesGutenbergOpdsSkipsNavigationAndRestrictsNextLinks() throws Exception {
        String base = OnlineBooks.gutenbergUrl("finance");
        assertEquals("https://www.gutenberg.org/ebooks/search.opds/?query=finance", base);
        String xml = "<feed xmlns='http://www.w3.org/2005/Atom'>"
                + "<link rel='next' href='/ebooks/search.opds/?query=finance&amp;start_index=26'/>"
                + "<entry><id>https://www.gutenberg.org/ebooks/authors/search.opds/?query=finance</id>"
                + "<title>Authors</title><content>One author matches.</content>"
                + "<link rel='subsection' href='/ebooks/authors/search.opds/?query=finance'/></entry>"
                + "<entry><id>https://www.gutenberg.org/ebooks/opds/</id><title>No records found.</title></entry>"
                + "<entry><id>https://www.gutenberg.org/ebooks/3300.opds</id>"
                + "<title>The Wealth of Nations</title><content>Adam Smith</content>"
                + "<link rel='subsection' href='/ebooks/3300.opds'/></entry>"
                + "<entry><id>https://www.gutenberg.org/ebooks/44213.opds</id>"
                + "<title>World War Vol XII</title><content>1,613 downloads</content></entry>"
                + "<entry><id>https://www.gutenberg.org/ebooks/3300.opds</id>"
                + "<title>Duplicate</title><content>Adam Smith</content></entry>"
                + "</feed>";
        OnlineBooks.GutenbergPage page = OnlineBooks.gutenberg(base, xml);
        assertEquals("https://www.gutenberg.org/ebooks/search.opds/?query=finance&start_index=26", page.next);
        assertEquals(2, page.books.size());
        OnlineBooks.Entry wealth = page.books.get(0);
        assertEquals("Adam Smith", wealth.author);
        assertEquals("古登堡计划", wealth.source());
        assertEquals("EPUB", wealth.formatLabel());
        assertEquals("https://www.gutenberg.org/cache/epub/3300/pg3300-images-3.epub", wealth.url());
        assertEquals("https://www.gutenberg.org/cache/epub/3300/pg3300.epub", wealth.fallbackUrl());
        assertEquals("", page.books.get(1).author);

        String evilNext = xml.replace("/ebooks/search.opds/?query=finance&amp;start_index=26",
                "https://evil.example/ebooks/search.opds/?start_index=26");
        assertNull(OnlineBooks.gutenberg(base, evilNext).next);
        assertThrows(IOException.class, () -> OnlineBooks.gutenberg(base, "<html>blocked</html>"));
    }

    @Test public void searchesShuCatalogByScriptsAuthorAndEncodesNestedPaths() throws Exception {
        List<OnlineBooks.Entry> simp = OnlineBooks.shuCatalog(new FileInputStream("src/main/assets/shu-index.txt"), "天工开物");
        assertEquals(1, simp.size());
        OnlineBooks.Entry book = simp.get(0);
        assertEquals("天工开物", book.title);
        assertEquals("宋應星", book.author);
        assertEquals("开源古籍库", book.source());
        assertEquals("TXT", book.formatLabel());
        assertTrue(book.isTxt());
        assertTrue(book.url().endsWith("/%E5%A4%A9%E5%B7%A5%E5%BC%80%E7%89%A9.txt"));

        assertEquals(book.key, OnlineBooks.shuCatalog(
                new FileInputStream("src/main/assets/shu-index.txt"), "天工開物").get(0).key);
        assertEquals(book.key, OnlineBooks.shuCatalog(
                new FileInputStream("src/main/assets/shu-index.txt"), "宋應星").get(0).key);

        List<OnlineBooks.Entry> lunyu = OnlineBooks.shuCatalog(new FileInputStream("src/main/assets/shu-index.txt"), "论语");
        assertTrue(lunyu.size() >= 2);
        assertEquals("论语", lunyu.get(0).title);
        assertTrue(lunyu.get(0).url().endsWith("/%E5%85%88%E7%A7%A6/%E8%AE%BA%E8%AF%AD.txt"));

        String badPath = "坏\t壞\t\t../secret.txt\t10\t1234567890123456789012345678901234567890\n";
        assertThrows(IOException.class, () -> OnlineBooks.shuCatalog(
                new ByteArrayInputStream(badPath.getBytes(StandardCharsets.UTF_8)), "坏"));
        String tooBig = "大\t大\t\t大.txt\t8388609\t1234567890123456789012345678901234567890\n";
        assertThrows(IOException.class, () -> OnlineBooks.shuCatalog(
                new ByteArrayInputStream(tooBig.getBytes(StandardCharsets.UTF_8)), "大"));
    }

    @Test public void filtersCourtVerdictsAndGovNoticesFromWikisourceUnlessExplicitlySearched() throws Exception {
        String encodedExclude = OnlineBooks.encode("-intitle:判决书");
        assertTrue(OnlineBooks.searchUrl("三体", 0).contains(encodedExclude));
        assertFalse(OnlineBooks.searchUrl("民事判决书", 0).contains(encodedExclude));

        String json = "{\"continue\":{\"sroffset\":12},\"query\":{\"search\":["
                + "{\"pageid\":1,\"ns\":0,\"title\":\"荷塘月色\"},"
                + "{\"pageid\":2,\"ns\":0,\"title\":\"某公司诉张三民事判决书\"},"
                + "{\"pageid\":3,\"ns\":0,\"title\":\"执行裁定书\"},"
                + "{\"pageid\":4,\"ns\":0,\"title\":\"關於開展某工作的通知\"},"
                + "{\"pageid\":5,\"ns\":0,\"title\":\"网络信息专项整治\"}]}}";
        OnlineBooks.Page page = OnlineBooks.wiki(json, "荷塘月色");
        assertEquals(1, page.books.size());
        assertEquals("荷塘月色", page.books.get(0).title);
        assertEquals(12, page.next);

        String onlyNoise = "{\"continue\":{\"sroffset\":12},\"query\":{\"search\":["
                + "{\"pageid\":2,\"ns\":0,\"title\":\"某公司诉张三民事判决书\"},"
                + "{\"pageid\":4,\"ns\":0,\"title\":\"關於開展某工作的通知\"}]}}";
        OnlineBooks.Page empty = OnlineBooks.wiki(onlyNoise, "财经");
        assertTrue(empty.books.isEmpty());
        assertEquals(-1, empty.next);

        OnlineBooks.Page legal = OnlineBooks.wiki(onlyNoise, "判决书");
        assertEquals(2, legal.books.size());
        assertEquals(12, legal.next);
    }
}
