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
}
