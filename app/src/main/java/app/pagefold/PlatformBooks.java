package app.pagefold;

import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import java.io.IOException;
import java.util.*;

/** These are external destinations only. They cannot be passed to BookDownload.fetch. */
final class PlatformBooks {
    private static final String ORIGIN = "https://weread.qq.com";

    static final class Item {
        final String title, author, url;
        Item(String title, String author, String url) {
            this.title = title;
            this.author = author;
            this.url = url;
        }
    }

    static String searchUrl(String query) {
        return ORIGIN + "/web/search/books?keyword=" + OnlineBooks.encode(OnlineBooks.query(query));
    }

    static List<Item> parse(String html) throws IOException {
        Document page = Jsoup.parse(html);
        List<Item> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Element row : page.select("li.wr_bookList_item")) {
            Element link = row.selectFirst("a.wr_bookList_item_link[href]");
            if (link == null) continue;
            String path = link.attr("href");
            String title = row.select(".wr_bookList_item_title").text();
            String author = row.select(".wr_bookList_item_author").text();
            if (title.isEmpty() || title.length() > 255 || author.length() > 512
                    || !path.matches("/web/(reader|bookDetail)/[A-Za-z0-9]{1,100}") || !seen.add(path)) continue;
            result.add(new Item(title, author, ORIGIN + path));
            if (result.size() == 20) break;
        }
        if (result.isEmpty() && page.selectFirst(".search_bookDetail_empty") == null) {
            throw new IOException("暂时无法读取微信读书的结果");
        }
        return result;
    }
}
