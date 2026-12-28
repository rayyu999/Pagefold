package app.pagefold;

import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.*;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Book names are data. Platform links never become download entries. */
final class OnlineBooks {
    private static final String CATALOG = "https://raw.githubusercontent.com/JINGBODAI/ChineseClassicaPublicBooks/"
            + "d7f74662e9fd2ca4f604efa71b9edc89f666e0bc/";
    private static final String SHU = "https://raw.githubusercontent.com/shjwudp/shu/"
            + "61aa02363241bcf32574708f1ff06ed698fb646b/books/";
    private static final String GUTENBERG = "https://www.gutenberg.org";
    private static final String WIKI = "https://zh.wikisource.org/w/api.php?action=query&format=json"
            + "&formatversion=2&list=search&srnamespace=0&srprop=&srlimit=12";
    private static final Pattern GUTENBERG_ID = Pattern.compile(
            "^(?:https?://www\\.gutenberg\\.org)?/ebooks/([1-9][0-9]{0,7})\\.opds$");
    private static final Pattern DOWNLOADS_TEXT = Pattern.compile("(?i)[0-9,]+\\s+downloads?");
    private static final String WIKI_EXCLUDE =
            " -intitle:判决书 -intitle:裁定书 -intitle:调解书 -intitle:决定书 -intitle:纠纷";
    private static final Pattern LEGAL_QUERY = Pattern.compile(
            "判决|判決|裁定|调解|調解|起诉|起訴|裁决|裁決|纠纷|糾紛|通知书|通知書|决定书|決定書|"
            + "抗诉|抗訴|答辩状|答辯狀|批复|批復|批複|复函|複函|专项整治|專項整治");
    private static final Pattern WIKI_NOISE = Pattern.compile(
            "判决书|判決書|裁定书|裁定書|调解书|調解書|起诉书|起訴書|裁决书|裁決書|抗诉书|抗訴書|"
            + "答辩状|答辯狀|决定书|決定書|通知书|通知書|纠纷|糾紛|专项整治|專項整治|"
            + "(?:关于|關於).+(?:的通知|的批复|的批復|的批複|的复函|的複函|的意见|的意見|"
            + "的公告|的通告|的决定|的決定|的办法|的辦法|的规定|的規定|的方案)");

    enum Kind { CHUANSHUO, WIKI, PINNED, OPDS, GUTENBERG, SHU }

    static final class Entry {
        final Kind kind;
        final String title, author, key, blob;
        final long size;
        private final String source, url;

        Entry(Kind kind, String title, String author, String source, String url, String key, long size, String blob) {
            this.kind = kind;
            this.title = title;
            this.author = author;
            this.source = source;
            this.url = url;
            this.key = key;
            this.size = size;
            this.blob = blob;
        }

        String source() { return source; }
        String url() { return url; }
        boolean isTxt() { return kind == Kind.SHU; }
        String formatLabel() { return isTxt() ? "TXT" : "EPUB"; }

        String fallbackUrl() {
            if (kind == Kind.GUTENBERG && url.endsWith("-images-3.epub")) {
                return url.substring(0, url.length() - "-images-3.epub".length()) + ".epub";
            }
            return null;
        }

        // Keep credits and contents in the book. Only change the initial reading position.
        int firstPage(Book book) {
            List<Book.Chapter> chapters = book.chapters;
            if (chapters.size() < 2) return 0;
            if (kind == Kind.CHUANSHUO) {
                int i = ("关于我们".equals(chapters.get(0).title)
                        || book.text.startsWith("关于我们", chapters.get(0).start)) ? 1 : 0;
                if (i < chapters.size() && "目录".equals(chapters.get(i).title)) i++;
                return i < chapters.size() ? chapters.get(i).start : 0;
            }
            if (kind != Kind.WIKI) return 0;
            String first = book.text.substring(0, Math.min(chapters.get(1).start, 256));
            if (first.contains("从维基文库导出") || first.contains("從維基文庫匯出")) {
                return chapters.get(1).start;
            }
            return 0;
        }
    }

    static final class Page {
        final List<Entry> books;
        final int next;
        Page(List<Entry> books, int next) {
            this.books = books;
            this.next = next;
        }
    }

    static final class GutenbergPage {
        final List<Entry> books;
        final String url, next;
        GutenbergPage(List<Entry> books, String url, String next) {
            this.books = books;
            this.url = url;
            this.next = next;
        }
    }

    static String query(String text) {
        return text.replace('　', ' ').replace("《", "").replace("》", "").trim();
    }

    static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String searchUrl(String name, int offset) {
        String title = query(name).replace('"', ' ').trim();
        if (title.isEmpty() || title.length() > 100 || offset < 0) throw new IllegalArgumentException("请输入书名");
        String search = "intitle:\"" + title + "\"";
        if (!LEGAL_QUERY.matcher(title).find()) search += WIKI_EXCLUDE;
        return WIKI + "&sroffset=" + offset + "&srsearch=" + encode(search);
    }

    // Each row holds the original filename stem, traditional alias, byte count and Git blob ID.
    static List<Entry> catalog(InputStream in, String name) throws IOException {
        String term = query(name).replace(" ", "");
        List<Entry> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            if (term.isEmpty()) return result;
            for (String row; (row = reader.readLine()) != null;) {
                String[] parts = row.split("\t", -1);
                if (parts.length != 4 || !parts[0].matches("[\\p{L}0-9()]+")
                        || !parts[2].matches("[1-9][0-9]{0,7}") || !parts[3].matches("[0-9a-f]{40}")) {
                    throw new IOException("传硕书目格式异常");
                }
                if (!parts[0].contains(term) && !parts[1].contains(term)) continue;
                Entry book = new Entry(Kind.CHUANSHUO, parts[0], "", "传硕公版书",
                        CATALOG + encode(parts[0]) + ".epub", "cs." + parts[3], Long.parseLong(parts[2]), parts[3]);
                if (parts[0].equals(term) || parts[1].equals(term)) result.add(0, book);
                else result.add(book);
            }
        }
        return result;
    }

    static Page wiki(String json) throws IOException {
        return wiki(json, "");
    }

    static Page wiki(String json, String query) throws IOException {
        try {
            JSONObject doc = new JSONObject(json);
            JSONArray rows = doc.getJSONObject("query").getJSONArray("search");
            List<Entry> hits = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            boolean allowLegal = query != null && LEGAL_QUERY.matcher(query).find();
            for (int i = 0; i < Math.min(rows.length(), 12); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || row.optInt("ns", -1) != 0) continue;
                long id = row.optLong("pageid", -1);
                String title = row.optString("title", "").trim();
                if (id < 1 || title.isEmpty() || title.length() > 255 || title.contains("消歧義")
                        || title.contains("消歧义") || (!allowLegal && WIKI_NOISE.matcher(title).find())
                        || !seen.add(id)) continue;
                hits.add(new Entry(Kind.WIKI, title, "", "中文维基文库",
                        "https://ws-export.wmcloud.org/?lang=zh&page=" + encode(title) + "&format=epub",
                        "ws.zh." + id, -1, null));
            }
            JSONObject more = doc.optJSONObject("continue");
            int next = hits.isEmpty() || more == null ? -1 : more.optInt("sroffset", -1);
            return new Page(hits, next);
        } catch (JSONException e) {
            throw new IOException("暂时无法读取维基文库的搜索结果", e);
        }
    }

    private static String tagName(Element el) {
        String name = el.normalName();
        return name.substring(name.lastIndexOf(':') + 1);
    }

    static String gutenbergUrl(String name) {
        String term = query(name);
        if (term.isEmpty() || term.length() > 100) throw new IllegalArgumentException("请输入书名");
        return GUTENBERG + "/ebooks/search.opds/?query=" + encode(term);
    }

    private static String resolveGutenbergNext(String base, String href) {
        if (href == null || href.isEmpty() || href.length() > 4096 || href.startsWith("///")) return null;
        try {
            URI url = href.startsWith("?")
                    ? URI.create(base.split("[?]", 2)[0] + href)
                    : URI.create(base).resolve(href);
            String path = url.getRawPath();
            if ("https".equalsIgnoreCase(url.getScheme())
                    && "www.gutenberg.org".equalsIgnoreCase(url.getHost())
                    && (url.getPort() == -1 || url.getPort() == 443)
                    && url.getRawUserInfo() == null
                    && url.getRawFragment() == null
                    && path != null && path.startsWith("/ebooks/search.opds/")) {
                String ascii = url.toASCIIString();
                return base.equals(ascii) ? null : ascii;
            }
        } catch (IllegalArgumentException ignored) { }
        return null;
    }

    static GutenbergPage gutenberg(String url, String xml) throws IOException {
        Element feed = Jsoup.parse(xml, "", Parser.xmlParser()).firstElementChild();
        if (feed == null || !"feed".equals(tagName(feed))) {
            throw new IOException("暂时无法读取古登堡计划的搜索结果");
        }
        String next = null;
        List<Entry> hits = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Element el : feed.children()) {
            String tag = tagName(el);
            if ("link".equals(tag) && "next".equals(el.attr("rel")) && next == null) {
                next = resolveGutenbergNext(url, el.attr("href"));
            } else if ("entry".equals(tag)) {
                String bookId = null, title = "", author = "";
                for (Element child : el.children()) {
                    String ctag = tagName(child);
                    if ("id".equals(ctag) && bookId == null) {
                        Matcher m = GUTENBERG_ID.matcher(child.text().trim());
                        if (m.matches()) bookId = m.group(1);
                    } else if ("link".equals(ctag) && "subsection".equals(child.attr("rel")) && bookId == null) {
                        Matcher m = GUTENBERG_ID.matcher(child.attr("href").trim());
                        if (m.matches()) bookId = m.group(1);
                    } else if ("title".equals(ctag)) {
                        title = child.text().trim();
                    } else if ("content".equals(ctag)) {
                        author = child.text().trim();
                    }
                }
                if (bookId == null || title.isEmpty() || title.length() > 255 || !seen.add(bookId)) continue;
                if (author.length() > 255 || DOWNLOADS_TEXT.matcher(author).matches()) author = "";
                hits.add(new Entry(Kind.GUTENBERG, title, author, "古登堡计划",
                        GUTENBERG + "/cache/epub/" + bookId + "/pg" + bookId + "-images-3.epub",
                        "pg." + bookId, -1, null));
            }
        }
        return new GutenbergPage(hits, url, next);
    }

    private static String normalized(String s) {
        return query(s).toLowerCase(Locale.ROOT).replace(" ", "");
    }

    static List<Entry> shuCatalog(InputStream in, String name) throws IOException {
        String term = normalized(name);
        List<Entry> exact = new ArrayList<>();
        List<Entry> partial = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            if (term.isEmpty()) return Collections.emptyList();
            for (String row; (row = reader.readLine()) != null;) {
                String[] parts = row.split("\t", -1);
                if (parts.length != 6) throw new IOException("古籍书目格式异常");
                String title = parts[0], trad = parts[1], author = parts[2];
                String relPath = parts[3], sizeStr = parts[4], blob = parts[5];
                if (title.isEmpty() || title.length() > 160 || author.length() > 160
                        || relPath.isEmpty() || relPath.startsWith("/") || relPath.contains("..")
                        || relPath.contains("\\") || !relPath.endsWith(".txt")
                        || !sizeStr.matches("[1-9][0-9]{0,7}") || !blob.matches("[0-9a-f]{40}")) {
                    throw new IOException("古籍书目格式异常");
                }
                long size = Long.parseLong(sizeStr);
                if (size > 8L * BookImporter.MIB) throw new IOException("古籍书目格式异常");
                String nTitle = normalized(title), nTrad = normalized(trad), nAuthor = normalized(author);
                if (!nTitle.contains(term) && !nTrad.contains(term) && !nAuthor.contains(term)) continue;
                String[] segments = relPath.split("/");
                StringBuilder encoded = new StringBuilder();
                for (int i = 0; i < segments.length; i++) {
                    if (i > 0) encoded.append('/');
                    encoded.append(encode(segments[i]));
                }
                Entry entry = new Entry(Kind.SHU, title, author, "开源古籍库",
                        SHU + encoded, "shu." + blob, size, blob);
                if (nTitle.equals(term) || nTrad.equals(term)) exact.add(entry);
                else partial.add(entry);
            }
        }
        List<Entry> result = new ArrayList<>(Math.min(50, exact.size() + partial.size()));
        for (Entry e : exact) {
            if (result.size() >= 50) break;
            result.add(e);
        }
        for (Entry e : partial) {
            if (result.size() >= 50) break;
            result.add(e);
        }
        return result;
    }
}
