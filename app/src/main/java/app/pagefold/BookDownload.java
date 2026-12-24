package app.pagefold;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.concurrent.TimeUnit;

/** One cancellable search or EPUB transfer. No caller-supplied URLs or storage paths. */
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
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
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

    OnlineBooks.Page search(String name, int offset) throws IOException {
        HttpURLConnection c = connect(OnlineBooks.searchUrl(name, offset), 15000);
        try (InputStream in = response(c); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            transfer(in, data, 512 * 1024, 25, null);
            return OnlineBooks.wiki(data.toString("UTF-8"));
        } finally {
            active = null;
            c.disconnect();
        }
    }

    Book fetch(OnlineBooks.Entry entry, File cache) throws IOException {
        HttpURLConnection c = connect(entry.url(), 60000);
        try (InputStream in = response(c)) {
            return readEpub(in, c.getContentLengthLong(), entry, cache);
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
        long expected = entry.size < 0 ? length : entry.size;
        if (expected > LIMIT || length > LIMIT) throw new IOException("EPUB 文件不能超过 32 MiB");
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
                long actual = transfer(input, out, expected < 0 ? LIMIT : expected, 120, digest);
                if (expected >= 0 && actual != expected) throw new IOException("书籍未下载完整，请重试");
            }
            if (digest != null) {
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(Integer.toHexString(256 + (b & 255)).substring(1));
                if (!entry.blob.equals(hex.toString())) throw new IOException("书籍文件与书目不符，请重试");
            }
            check();
            Book parsed = BookImporter.read(file, entry.title + ".epub");
            check();
            return parsed;
        } finally {
            file.delete();
        }
    }
}
