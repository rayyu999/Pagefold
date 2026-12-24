package app.pagefold;

import org.json.*;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Book names are data. Only the two configured services supply addresses. */
final class OnlineBooks {
    private static final String CATALOG = "https://raw.githubusercontent.com/JINGBODAI/ChineseClassicaPublicBooks/"
            + "d7f74662e9fd2ca4f604efa71b9edc89f666e0bc/";
    private static final String WIKI = "https://zh.wikisource.org/w/api.php?action=query&format=json"
            + "&formatversion=2&list=search&srnamespace=0&srprop=&srlimit=12";

    static final class Entry {
        final String title, key, blob;
        final long size;

        private Entry(String title, String key, long size, String blob) {
            this.title = title;
            this.key = key;
            this.size = size;
            this.blob = blob;
        }

        String source() { return blob == null ? "中文维基文库" : "传硕公版书"; }

        // Keep credits and contents in the book. Only change the initial reading position.
        int firstPage(Book book) {
            List<Book.Chapter> chapters = book.chapters;
            if (chapters.size() < 2) return 0;
            if (blob != null) {
                int i = "关于我们".equals(chapters.get(0).title) ? 1 : 0;
                if ("目录".equals(chapters.get(i).title)) i++;
                return i < chapters.size() ? chapters.get(i).start : 0;
            }
            String first = book.text.substring(0, Math.min(chapters.get(1).start, 256));
            if (first.contains("从维基文库导出") || first.contains("從維基文庫匯出")) {
                return chapters.get(1).start;
            }
            return 0;
        }

        String url() {
            if (blob != null) return CATALOG + encode(title) + ".epub";
            return "https://ws-export.wmcloud.org/?lang=zh&page=" + encode(title) + "&format=epub";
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

    static String query(String text) {
        return text.replace('　', ' ').replace("《", "").replace("》", "").trim();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String searchUrl(String name, int offset) {
        String title = query(name).replace('"', ' ').trim();
        if (title.isEmpty() || title.length() > 100 || offset < 0) throw new IllegalArgumentException("请输入书名");
        return WIKI + "&sroffset=" + offset + "&srsearch=" + encode("intitle:\"" + title + "\"");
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
                Entry book = new Entry(parts[0], "cs." + parts[3], Long.parseLong(parts[2]), parts[3]);
                if (parts[0].equals(term) || parts[1].equals(term)) result.add(0, book);
                else result.add(book);
            }
        }
        return result;
    }

    static Page wiki(String json) throws IOException {
        try {
            JSONObject doc = new JSONObject(json);
            JSONArray rows = doc.getJSONObject("query").getJSONArray("search");
            List<Entry> hits = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (int i = 0; i < Math.min(rows.length(), 12); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || row.optInt("ns", -1) != 0) continue;
                long id = row.optLong("pageid", -1);
                String title = row.optString("title", "").trim();
                if (id < 1 || title.isEmpty() || title.length() > 255 || title.contains("消歧義")
                        || title.contains("消歧义") || !seen.add(id)) continue;
                hits.add(new Entry(title, "ws.zh." + id, -1, null));
            }
            JSONObject more = doc.optJSONObject("continue");
            return new Page(hits, more == null ? -1 : more.optInt("sroffset", -1));
        } catch (JSONException e) {
            throw new IOException("暂时无法读取维基文库的搜索结果", e);
        }
    }
}
