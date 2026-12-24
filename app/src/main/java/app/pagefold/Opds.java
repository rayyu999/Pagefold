package app.pagefold;

import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** An OPDS 1.x catalog. Discovery, paging and downloads stay on its HTTPS origin. */
final class Opds {
    static final int MAX_SOURCES = 6;
    private static final String TERMS = "{searchTerms}";
    private static final String GET = "http://opds-spec.org/acquisition";
    private static final String LOCAL = "https://raw.githubusercontent.com/";
    final String name, address;
    final boolean enabled;
    private final URI origin;

    Opds(String name, String address, boolean enabled) {
        this.name = name.trim();
        this.address = address.trim();
        this.enabled = enabled;
        if (this.name.isEmpty() || this.name.length() > 32 || this.address.length() > 2048) {
            throw new IllegalArgumentException("请填写书库名称和地址");
        }
        origin = URI.create(this.address.replace(TERMS, "probe"));
        if (!secure(origin) || !Objects.equals(origin.getRawAuthority(),
                URI.create(this.address.replace(TERMS, "other")).getRawAuthority())) {
            throw new IllegalArgumentException("请填写不含账号密码的 HTTPS 地址");
        }
    }

    private static boolean secure(URI u) {
        return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null
                && u.getRawUserInfo() == null && u.getRawFragment() == null
                && u.getPort() != 0 && u.getPort() <= 65535;
    }

    private static int port(URI u) { return u.getPort() == -1 ? 443 : u.getPort(); }

    private String resolve(String base, String href) {
        if (base == null || href.isEmpty() || href.length() > 4096 || href.startsWith("///")) return null;
        try {
            // URI.resolve("?page=2") drops the last path segment on some runtimes.
            URI url = href.startsWith("?") ? URI.create(base.split("[?]", 2)[0] + href) : URI.create(base).resolve(href);
            if (secure(url) && origin.getHost().equalsIgnoreCase(url.getHost()) && port(origin) == port(url)) {
                return url.toASCIIString();
            }
        } catch (IllegalArgumentException ignored) { }
        return null;
    }

    private String baseOf(String parent, Element el) {
        String path = el.attr("xml:base");
        return path.isEmpty() ? parent : resolve(parent, path);
    }

    private static String expand(String template, String term) {
        if (template.length() > 4096) return "";
        // Drop optional OpenSearch query parameters. Unknown required variables
        // keep their braces and will be rejected by URI parsing.
        int query = template.indexOf('?');
        if (query >= 0 && template.contains("?}")) {
            StringJoiner pairs = new StringJoiner("&");
            for (String pair : template.substring(query + 1).split("&")) {
                if (!pair.matches("[^={}]+=[{][\\w.:-]+[?][}]")) pairs.add(pair);
            }
            template = template.substring(0, query) + (pairs.length() == 0 ? "" : "?" + pairs);
        }
        return template.replace(TERMS, OnlineBooks.encode(term).replace(".", "%2E"));
    }

    String start(String term) { return expand(address, term); }

    static final class Page {
        final String url;
        final List<OnlineBooks.Entry> books = new ArrayList<>();
        String next, description, search;

        Page(String url) { this.url = url; }
    }

    private static boolean tag(Element e, String name) {
        String tag = e.normalName();
        return tag.substring(tag.lastIndexOf(':') + 1).equals(name);
    }

    private static Element root(String xml, String name) throws IOException {
        Element el = Jsoup.parse(xml, "", Parser.xmlParser()).firstElementChild();
        if (el == null || !tag(el, name)) throw new IOException("书库没有返回有效的 OPDS 目录");
        return el;
    }

    private static String type(Element el) {
        return el.attr("type").split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    String describe(String base, String xml, String term) throws IOException {
        Element description = root(xml, "opensearchdescription");
        String parent = baseOf(base, description);
        for (Element el : description.children()) {
            String template = el.attr("template");
            if (!tag(el, "url") || !type(el).equals("application/atom+xml") || !template.contains(TERMS)
                    || (el.hasAttr("method") && !"GET".equalsIgnoreCase(el.attr("method")))) continue;
            String url = resolve(baseOf(parent, el), expand(template, term));
            if (url != null) return url;
        }
        throw new IOException("书库没有可用的同源搜索地址");
    }

    Page parse(String base, String xml, String term, boolean discover) throws IOException {
        return parse(base, xml, term, discover, false);
    }

    static List<OnlineBooks.Entry> builtin(String xml, String term) throws IOException {
        return new Opds("财经与管理", LOCAL, true).parse(LOCAL, xml, term, false, true).books;
    }

    private Page parse(String base, String xml, String term, boolean discover, boolean pinned) throws IOException {
        Page page = new Page(base);
        Set<String> seen = new HashSet<>();
        String needle = normalized(term);
        boolean navigation = false, acquisition = false;
        Element feed = root(xml, "feed");
        String parent = baseOf(base, feed);
        String untypedSearch = null;
        for (Element el : feed.children()) {
            if (tag(el, "link")) {
                String href = el.attr("href");
                String linkBase = baseOf(parent, el);
                if ("next".equals(el.attr("rel")) && page.next == null) {
                    String next = resolve(linkBase, href);
                    if (!base.equals(next)) page.next = next;
                } else if (discover && "search".equals(el.attr("rel"))) {
                    String mime = type(el);
                    if (mime.equals("application/opensearchdescription+xml") && page.description == null) {
                        page.description = resolve(linkBase, href);
                    } else if (href.contains(TERMS) && page.search == null) {
                        if (mime.equals("application/atom+xml")) page.search = resolve(linkBase, expand(href, term));
                        else if (mime.isEmpty() && untypedSearch == null) untypedSearch = resolve(linkBase, expand(href, term));
                    }
                }
            } else if (tag(el, "entry")) {
                for (Element child : el.children()) {
                    if (!tag(child, "link")) continue;
                    if (type(child).equals("application/atom+xml")) navigation = true;
                    if (child.attr("rel").startsWith(GET)) acquisition = true;
                }
                if (needle.isEmpty()) continue;
                OnlineBooks.Entry hit = book(baseOf(parent, el), el, needle, pinned);
                if (hit != null && seen.add(hit.key)) page.books.add(hit);
            }
        }
        if (page.search == null && page.description == null) page.search = untypedSearch;
        if (discover && navigation && !acquisition && page.search == null && page.description == null) {
            throw new IOException("请填写 OPDS 下载目录或搜索模板");
        }
        return page;
    }

    private static String normalized(String s) {
        return OnlineBooks.query(s).toLowerCase(Locale.ROOT).replaceAll("[\\s·•・]+", "");
    }

    private OnlineBooks.Entry book(String base, Element entry, String needle, boolean pinned) throws IOException {
        String title = "", id = "", author = "";
        StringBuilder subjects = new StringBuilder();
        Element file = null;
        String url = null;
        for (Element el : entry.children()) {
            if (tag(el, "title")) title = el.text();
            if (tag(el, "id")) id = el.text();
            if (tag(el, "category")) subjects.append(' ').append(el.attr("term"));
            if (tag(el, "author")) {
                for (Element child : el.children()) {
                    if (tag(child, "name")) author = (author + " " + child.text()).trim();
                }
            }
            if (file != null || !tag(el, "link") || !type(el).equals("application/epub+zip")) continue;
            String rel = el.attr("rel");
            if (!rel.equals(GET) && !rel.equals(GET + "/open-access")) continue;
            // Indirect acquisitions and prices require an extra step outside the reader.
            if (el.childrenSize() > 0) continue;
            url = resolve(baseOf(base, el), el.attr("href"));
            if (url != null) file = el;
        }
        if (file == null || title.isEmpty() || title.length() > 255 || author.length() > 512
                || !normalized(title + "|" + author + "|" + subjects).contains(needle)) return null;
        if (pinned) {
            String blob = file.attr("pf:blob");
            if (!blob.matches("[0-9a-f]{40}") || !file.attr("length").matches("[1-9][0-9]{0,7}")) {
                throw new IOException("内置书目格式异常");
            }
            return new OnlineBooks.Entry(OnlineBooks.Kind.PINNED, title, author, file.attr("pf:source"),
                    url, "open." + blob, Long.parseLong(file.attr("length")), blob);
        }
        String identity = address + "\n" + (id.isEmpty() ? url : id);
        String key = "opds." + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        return new OnlineBooks.Entry(OnlineBooks.Kind.OPDS, title, author, name, url, key, -1, null);
    }

    static String encode(List<Opds> sources) {
        JSONArray data = new JSONArray();
        for (Opds s : sources) data.put(new JSONArray().put(s.name).put(s.address).put(s.enabled));
        return data.toString();
    }

    static List<Opds> decode(String json) {
        List<Opds> sources = new ArrayList<>();
        try {
            JSONArray data = new JSONArray(json);
            for (int i = 0; i < Math.min(data.length(), MAX_SOURCES); i++) {
                try {
                    JSONArray row = data.getJSONArray(i);
                    sources.add(new Opds(row.getString(0), row.getString(1), row.getBoolean(2)));
                } catch (JSONException | IllegalArgumentException ignored) { }
            }
        } catch (JSONException ignored) { }
        return sources;
    }
}
