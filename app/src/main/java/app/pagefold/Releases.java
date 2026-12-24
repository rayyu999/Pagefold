package app.pagefold;

import org.json.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.regex.*;

final class Releases {
    static final String REPOSITORY = "rayyu999/Pagefold";
    static final String PAGE = "https://github.com/" + REPOSITORY + "/releases";
    static final String API = "https://api.github.com/repos/" + REPOSITORY + "/releases?per_page=100";
    private static final String NUMBER = "(0|[1-9][0-9]*)";
    private static final String IDS = "[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*";
    private static final Pattern SEMVER = Pattern.compile("v?" + NUMBER + "\\." + NUMBER + "\\." + NUMBER
            + "(?:-(" + IDS + "))?(?:\\+" + IDS + ")?");

    static final class Entry {
        final String tag, version;
        final boolean prerelease;
        final Asset asset;

        Entry(String tag, boolean prerelease, Asset asset) {
            this.tag = tag;
            this.version = tag.startsWith("v") ? tag.substring(1) : tag;
            this.prerelease = prerelease;
            this.asset = asset;
        }

        boolean newerThan(String installed) { return compare(tag, installed) > 0; }
        String page() { return PAGE + "/tag/" + tag; }
        String apkName() { return "Pagefold-" + version + ".apk"; }
        String downloadUrl() { return PAGE + "/download/" + tag + "/" + apkName(); }

        Entry withDigest(String digest, long size) {
            if (digest == null || !digest.matches("[a-fA-F0-9]{64}") || size <= 0 || size > 128L * 1024 * 1024) return this;
            return new Entry(tag, prerelease, new Asset(downloadUrl(), digest, apkName(), size));
        }
    }

    private static boolean preferred(String tag, boolean prerelease, Entry best) {
        if (best == null) return true;
        int order = compare(tag, best.tag);
        return order > 0 || (order == 0 && best.prerelease && !prerelease);
    }

    static final class Asset {
        final String url, sha256, name;
        final long size;

        private Asset(String url, String sha256, String name, long size) {
            this.url = url;
            this.sha256 = sha256;
            this.name = name;
            this.size = size;
        }
    }

    private static Matcher parse(String tag) {
        if (tag == null || tag.length() > 128) return null;
        Matcher m = SEMVER.matcher(tag);
        if (!m.matches()) return null;
        if (m.group(4) != null) {
            for (String part : m.group(4).split("\\.")) if (part.matches("0[0-9]+")) return null;
        }
        return m;
    }

    static boolean isPreview(String tag) {
        Matcher version = parse(tag);
        return version != null && version.group(4) != null;
    }

    private static int numeric(String left, String right) {
        // Canonical decimal strings have no leading zeros. Avoid bounded integer parsing.
        return left.length() == right.length() ? left.compareTo(right) : Integer.compare(left.length(), right.length());
    }

    static int compare(String first, String second) {
        Matcher a = parse(first), b = parse(second);
        if (a == null || b == null) throw new IllegalArgumentException("无效版本号");
        for (int i = 1; i <= 3; i++) {
            int order = numeric(a.group(i), b.group(i));
            if (order != 0) return order;
        }
        if (a.group(4) == null) return b.group(4) == null ? 0 : 1;
        if (b.group(4) == null) return -1;
        String[] aa = a.group(4).split("\\."), bb = b.group(4).split("\\.");
        for (int i = 0; i < Math.min(aa.length, bb.length); i++) {
            boolean an = aa[i].matches("[0-9]+"), bn = bb[i].matches("[0-9]+");
            if (an != bn) return an ? -1 : 1;
            int order = an ? numeric(aa[i], bb[i]) : aa[i].compareTo(bb[i]);
            if (order != 0) return order;
        }
        return Integer.compare(aa.length, bb.length);
    }

    static Entry fromApi(String json, boolean preview) throws IOException {
        try {
            JSONArray rows = new JSONArray(json);
            Entry best = null;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || !Boolean.FALSE.equals(row.opt("draft"))
                        || !(row.opt("prerelease") instanceof Boolean)) continue;
                String tag = row.optString("tag_name", "");
                if (parse(tag) == null) continue;
                boolean prerelease = row.getBoolean("prerelease") || isPreview(tag);
                if (!preview && prerelease) continue;
                if (preferred(tag, prerelease, best)) {
                    best = new Entry(tag, prerelease, findAsset(tag, row.optJSONArray("assets")));
                }
            }
            return best;
        } catch (JSONException e) {
            throw new IOException("无法识别 GitHub 的发布列表", e);
        }
    }

    private static Asset findAsset(String tag, JSONArray assets) {
        if (assets == null) return null;
        String name = "Pagefold-" + (tag.startsWith("v") ? tag.substring(1) : tag) + ".apk";
        String url = PAGE + "/download/" + tag + "/" + name;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null || !name.equals(a.optString("name")) || !"uploaded".equals(a.optString("state"))
                    || !url.equals(a.optString("browser_download_url"))) continue;
            long size = a.optLong("size", 0);
            String digest = a.optString("digest", "");
            if (size > 0 && size <= 128L * 1024 * 1024 && digest.matches("sha256:[a-fA-F0-9]{64}")) {
                return new Asset(url, digest.substring(7), name, size);
            }
        }
        return null;
    }

    static String pageDigest(String html, Entry release) {
        String path = release.downloadUrl().substring("https://github.com".length());
        for (Element row : Jsoup.parse(html).select("li")) {
            Element link = row.selectFirst("a[href]");
            Element copy = row.selectFirst("clipboard-copy[value]");
            if (link == null || copy == null || !link.attr("href").equals(path)) continue;
            String value = copy.attr("value");
            if (value.matches("sha256:[0-9a-fA-F]{64}")) return value.substring(7);
        }
        return null;
    }

    static final class UnconfirmedPageException extends IOException {}

    // A stable release may be on a later page. Only the Latest badge confirms it here.
    static Entry fromPage(String html, boolean preview) throws IOException {
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        doc.select("[data-test-selector=body-content],.markdown-body").remove();
        String prefix = "/" + REPOSITORY + "/releases/";
        Entry best = null;
        org.jsoup.select.Elements sections = doc.select("section[data-release-anchor]");
        if (sections.isEmpty() && doc.select("h2").text().replace('’', '\'').contains("There aren't any releases here")) {
            return null;
        }
        for (Element section : sections) {
            String anchor = section.attr("data-release-anchor");
            if (!anchor.startsWith("release-")) continue;
            String tag = anchor.substring(8);
            if (parse(tag) == null) continue;
            boolean found = false, latest = false;
            for (Element link : section.select("a[href]")) {
                if (link.attr("href").equals(prefix + "tag/" + tag)) found = true;
                if (link.attr("href").equals(prefix + "latest")) latest = true;
            }
            if (!found) continue;
            boolean prerelease = isPreview(tag) || section.selectFirst(".Label--warning") != null;
            if (!preview && (!latest || prerelease)) continue;
            if (preferred(tag, prerelease, best)) best = new Entry(tag, prerelease, null);
        }
        if (best == null) throw new UnconfirmedPageException();
        return best;
    }
}
