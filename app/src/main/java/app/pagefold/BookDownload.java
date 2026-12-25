package app.pagefold;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.concurrent.TimeUnit;

/** One cancellable search or EPUB transfer. Each request validates its source before connecting. */
final class BookDownload {
    private static final int LIMIT = 32 * BookImporter.MIB;
    private volatile boolean cancelled;
    private volatile HttpURLConnection active;

    void cancel() {
        cancelled = true;
        HttpURLConnection connection = active;
        if (connection != null) connection.disconnect();
    }

    private void check() throws InterruptedIOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private HttpURLConnection connect(String url, int timeout) throws IOException {
        check();
        URL target = new URL(url);
        if (!"https".equals(target.getProtocol()) || target.getUserInfo() != null) throw new IOException("书源地址无效");
        HttpURLConnection c = (HttpURLConnection) target.openConnection();
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(timeout);
        c.setRequestProperty("User-Agent", "Pagefold/" + BuildConfig.VERSION_NAME
                + " (https://github.com/rayyu999/Pagefold)");
        c.setRequestProperty("Accept-Encoding", "identity");
        active = c;
        return c;
    }

    private InputStream response(HttpURLConnection c) throws IOException {
        check();
        int status = c.getResponseCode();
        if (status == 429) throw new IOException("书源请求过多，请稍后重试");
        if (status != 200) throw new IOException("书源暂时不可用，请稍后重试");
        return c.getInputStream();
    }

    private String text(String url, int limit) throws IOException {
        HttpURLConnection c = connect(url, 15000);
        try (InputStream in = response(c); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            transfer(in, data, limit, 25, null);
            return data.toString("UTF-8");
        } finally {
            active = null;
            c.disconnect();
        }
    }

    OnlineBooks.Page search(String name, int offset) throws IOException {
        return OnlineBooks.wiki(text(OnlineBooks.searchUrl(name, offset), 512 * 1024), name);
    }

    OnlineBooks.GutenbergPage gutenberg(String name, String next) throws IOException {
        String url = next == null ? OnlineBooks.gutenbergUrl(name) : next;
        if (!url.startsWith("https://www.gutenberg.org/ebooks/search.opds/")) throw new IOException("书源地址无效");
        return OnlineBooks.gutenberg(url, text(url, 2 * BookImporter.MIB));
    }

    java.util.List<PlatformBooks.Item> platform(String name) throws IOException {
        return PlatformBooks.parse(text(PlatformBooks.searchUrl(name), BookImporter.MIB));
    }

    Opds.Page catalog(Opds source, String term, String next) throws IOException {
        String url = next == null ? source.start(term) : next;
        boolean discover = next == null && url.equals(source.address);
        Opds.Page page = source.parse(url, text(url, 2 * BookImporter.MIB), term, discover);
        String search = page.search;
        if (search == null && page.description != null) {
            search = source.describe(page.description, text(page.description, 128 * 1024), term);
        }
        // Discovery only runs on the initial catalog, never on results or next pages.
        if (search == null || search.equals(url)) return page;
        return source.parse(search, text(search, 2 * BookImporter.MIB), term, false);
    }

    Book fetch(OnlineBooks.Entry entry, File cache) throws IOException {
        HttpURLConnection c = connect(entry.url(), 60000);
        try {
            if (entry.kind == OnlineBooks.Kind.GUTENBERG && c.getResponseCode() == 404
                    && entry.fallbackUrl() != null) {
                active = null;
                c.disconnect();
                c = connect(entry.fallbackUrl(), 60000);
                if (c.getResponseCode() == 404) throw new IOException("该书暂无可下载的 EPUB 版本");
            }
            try (InputStream in = response(c)) {
                return readEpub(in, c.getContentLengthLong(), entry, cache);
            }
        } finally {
            active = null;
            c.disconnect();
        }
    }

    private long transfer(InputStream input, OutputStream output, long limit, int seconds,
                          MessageDigest digest) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        long total = 0;
        byte[] buffer = new byte[32768];
        for (;;) {
            check();
            int count = input.read(buffer);
            check();
            if (System.nanoTime() > deadline) throw new SocketTimeoutException();
            if (count == -1) return total;
            total += count;
            if (total > limit) throw new IOException("书源返回的内容过大或长度不符");
            if (digest != null) digest.update(buffer, 0, count);
            output.write(buffer, 0, count);
        }
    }

    Book readEpub(InputStream input, long length, OnlineBooks.Entry entry, File cache) throws IOException {
        check();
        long maxBytes = entry.isTxt() ? 8L * BookImporter.MIB : LIMIT;
        long expected = entry.size < 0 ? length : entry.size;
        if (expected > maxBytes || length > maxBytes) {
            throw new IOException(entry.isTxt() ? "TXT 文件不能超过 8 MiB" : "EPUB 文件不能超过 32 MiB");
        }
        if (length == 0 || (length >= 0 && length != expected)) throw new IOException("书籍文件长度不符");
        MessageDigest digest = null;
        if (entry.blob != null) {
            // Compare with the blob ID in the pinned Git tree as well as the HTTP size.
            try { digest = MessageDigest.getInstance("SHA-1"); }
            catch (NoSuchAlgorithmException e) { throw new IOException(e); }
            digest.update(("blob " + expected + "\0").getBytes(StandardCharsets.US_ASCII));
        }
        File file = File.createTempFile("online-", ".part", cache);
        try {
            try (OutputStream out = new FileOutputStream(file)) {
                long actual = transfer(input, out, expected < 0 ? maxBytes : expected, 120, digest);
                if (expected >= 0 && actual != expected) throw new IOException("书籍未下载完整，请重试");
            }
            if (digest != null) {
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(Integer.toHexString(256 + (b & 255)).substring(1));
                if (!entry.blob.equals(hex.toString())) throw new IOException("书籍文件与书目不符，请重试");
            }
            check();
            Book parsed = entry.isTxt()
                    ? BookImporter.readTextDownload(file, entry.title, entry.author)
                    : BookImporter.readDownload(file, entry.title);
            check();
            return parsed;
        } finally {
            file.delete();
        }
    }
}
