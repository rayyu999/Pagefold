package app.pagefold;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

final class UpdateClient {
    private volatile HttpURLConnection active;
    private volatile boolean cancelled;

    void cancel() {
        cancelled = true;
        HttpURLConnection connection = active;
        if (connection != null) connection.disconnect();
    }

    private void checkActive() throws InterruptedIOException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private HttpURLConnection connect(String url) throws IOException {
        checkActive();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "Pagefold-Android");
        c.setRequestProperty("Accept-Encoding", "identity");
        if (url.equals(Releases.API)) c.setRequestProperty("Accept", "application/vnd.github+json");
        active = c;
        return c;
    }

    Releases.Entry check(boolean preview) throws IOException {
        HttpURLConnection c = connect(Releases.API);
        try {
            int status = c.getResponseCode();
            if (status == 200) return Releases.fromApi(body(c), preview);
            if (status != 403 && status != 429) throw new IOException("GitHub HTTP " + status);
        } finally {
            c.disconnect();
        }
        Releases.Entry result;
        c = connect(Releases.PAGE);
        try {
            if (c.getResponseCode() != 200) throw new IOException("GitHub 暂时限制查询");
            result = Releases.fromPage(body(c), preview);
        } finally {
            c.disconnect();
        }
        if (result == null || !result.newerThan(BuildConfig.VERSION_NAME)) return result;
        try {
            c = connect(Releases.PAGE + "/expanded_assets/" + result.tag);
            String digest;
            try {
                if (c.getResponseCode() != 200) return result;
                digest = Releases.pageDigest(body(c), result);
            } finally {
                c.disconnect();
            }
            return digest == null ? result : result.withDigest(digest, assetSize(result.downloadUrl()));
        } catch (IOException unavailable) {
            // The version is known. Leave the release link available for manual download.
            return result;
        }
    }

    private long assetSize(String url) throws IOException {
        for (int i = 0; i <= 4; i++) {
            HttpURLConnection c = connect(url);
            try {
                c.setRequestMethod("HEAD");
                int status = c.getResponseCode();
                if (status == 200) return c.getContentLengthLong();
                if (!redirect(status)) return -1;
                url = c.getHeaderField("Location");
                if (!trustedRedirect(url)) return -1;
            } finally {
                c.disconnect();
            }
        }
        return -1;
    }

    private static boolean redirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private String body(HttpURLConnection c) throws IOException {
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream result = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[16384];
            long deadline = System.nanoTime() + 20_000_000_000L;
            for (int n; (n = in.read(bytes)) != -1;) {
                checkActive();
                if (System.nanoTime() > deadline) throw new SocketTimeoutException();
                if (result.size() + n > 4 * 1024 * 1024) throw new IOException("发布列表过大");
                result.write(bytes, 0, n);
            }
            return result.toString(StandardCharsets.UTF_8.name());
        }
    }

    static boolean trustedRedirect(String target) {
        if (target == null || target.length() > 8192) return false;
        try {
            URI uri = new URI(target);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && uri.getRawUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && ("release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host)
                    || "github-releases.githubusercontent.com".equals(host));
        } catch (URISyntaxException e) { return false; }
    }

    void download(Releases.Asset asset, File destination) throws IOException {
        String url = asset.url;
        for (int i = 0; i <= 4; i++) {
            HttpURLConnection c = connect(url);
            try {
                int status = c.getResponseCode();
                if (redirect(status)) {
                    url = c.getHeaderField("Location");
                    if (!trustedRedirect(url)) throw new IOException("更新地址不可信");
                    continue;
                }
                if (status != 200) throw new IOException("无法下载更新");
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(destination)) {
                    copyVerified(in, out, asset);
                }
                checkActive();
                return;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("更新地址重定向过多");
    }

    static void copyVerified(InputStream in, OutputStream out, Releases.Asset asset) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        long length = 0;
        byte[] buffer = new byte[32768];
        long deadline = System.nanoTime() + 300_000_000_000L;
        for (int n; (n = in.read(buffer)) != -1;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (System.nanoTime() > deadline) throw new SocketTimeoutException();
            length += n;
            if (length > asset.size) throw new IOException("安装包长度不符");
            digest.update(buffer, 0, n);
            out.write(buffer, 0, n);
        }
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 255));
        if (length != asset.size || !actual.toString().equalsIgnoreCase(asset.sha256)) {
            throw new IOException("安装包校验失败");
        }
    }
}
