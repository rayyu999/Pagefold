package app.pagefold;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class UpdateTest {
    private static final String TAG = "v0.1.1-beta.2";
    private static final String NAME = "Pagefold-0.1.1-beta.2.apk";
    private static final String URL = "https://github.com/rayyu999/Pagefold/releases/download/" + TAG + "/" + NAME;
    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private static JSONObject row(String tag, boolean beta) throws Exception {
        return new JSONObject().put("tag_name", tag).put("prerelease", beta).put("draft", false);
    }

    private static JSONObject apk() throws Exception {
        return new JSONObject().put("name", NAME).put("size", 3).put("state", "uploaded")
                .put("digest", "sha256:" + HASH).put("browser_download_url", URL);
    }

    private static Releases.Entry release(JSONObject asset) throws Exception {
        return Releases.fromApi(new JSONArray().put(row(TAG, true)
                .put("assets", new JSONArray().put(asset))).toString(), true);
    }

    @Test public void sortsNumbersAndPrereleasesSemantically() {
        assertTrue(Releases.compare("v0.11.0", "0.9.99") > 0);
        assertTrue(Releases.compare("0.1.1-beta.10", "0.1.1-beta.2") > 0);
        assertTrue(Releases.compare("0.1.1", "0.1.1-rc.1") > 0);
        assertTrue(Releases.compare("1.0.0-beta.1", "1.0.0-beta") > 0);
        assertTrue(Releases.compare("1.0.0-1", "1.0.0-alpha") < 0);
        assertEquals(0, Releases.compare("1.0.0+build.3", "v1.0.0+abc"));
    }

    @Test public void channelsIgnoreDraftsBogusTagsAndImplicitBetas() throws Exception {
        String json = new JSONArray().put(row("v0.1.1-beta.10", false)).put(row("v0.1.0", false))
                .put(row("v0.1.1-beta.2", true)).put(row("v9.0.0", false).put("draft",true))
                .put(row("v2.03.0", false)).put(row("v8.0.0-beta.01", true))
                .put(row("v0.0.1", false)).put(row("nightly", false)).toString();
        assertEquals("v0.1.0", Releases.fromApi(json, false).tag);
        assertEquals("v0.1.1-beta.10", Releases.fromApi(json, true).tag);
        assertNull(Releases.fromApi("[" + row("v1.0.0", true) + "]", false));
        assertNull(Releases.fromApi("[]", true));
        assertThrows(IOException.class, () -> Releases.fromApi("not-json", false));
    }

    @Test public void sameVersionOrOlderIsNeverAnUpdate() throws Exception {
        Releases.Entry item = release(apk());
        assertFalse(item.newerThan("0.1.1-beta.2"));
        assertFalse(item.newerThan("0.1.1"));
        assertTrue(item.newerThan("0.1.1-beta.1"));
        assertEquals("https://github.com/rayyu999/Pagefold/releases/tag/" + TAG, item.page());
    }

    @Test public void onlyExactRepositoryAndDigestCanSupplyApk() throws Exception {
        assertEquals(URL, release(apk()).asset.url);
        assertEquals(HASH, release(apk()).asset.sha256);
        assertNull(release(apk().put("digest", "missing")).asset);
        assertNull(release(apk().put("size", 0)).asset);
        assertNull(release(apk().put("name", "other.apk")).asset);
        assertNull(release(apk().put("browser_download_url", URL.replace("Pagefold/", "Foldmail/"))).asset);
        assertNull(release(apk().put("browser_download_url", URL + "?url=bad")).asset);
    }

    @Test public void rateLimitFallbackDoesNotTrustReleaseNotes() throws Exception {
        String html = "<section data-release-anchor='release-v0.1.0'>" +
                "<a href='/rayyu999/Pagefold/releases/tag/v0.1.0'>0.1</a>" +
                "<a href='/rayyu999/Pagefold/releases/latest'>Latest</a></section>" +
                "<section data-release-anchor='release-v0.2.0-beta.2'>" +
                "<a href='/rayyu999/Pagefold/releases/tag/v0.2.0-beta.2'>Beta</a>" +
                "<div data-test-selector='body-content'><a href='/rayyu999/Pagefold/releases/tag/v9.0.0'>note</a></div></section>";
        assertEquals("v0.1.0", Releases.fromPage(html, false).tag);
        assertEquals("v0.2.0-beta.2", Releases.fromPage(html, true).tag);
        assertThrows(IOException.class, () -> Releases.fromPage("<html>oops</html>", false));
    }

    @Test public void validatesFileBytesAndDownloadHosts() throws Exception {
        Releases.Asset asset = release(apk()).asset;
        for (String source : new String[]{"a", "abcde", "bad"}) {
            assertThrows(IOException.class, () -> UpdateClient.copyVerified(
                    new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)), new ByteArrayOutputStream(), asset));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        UpdateClient.copyVerified(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)), out, asset);
        assertEquals("abc", out.toString("UTF-8"));
        assertTrue(UpdateClient.trustedRedirect("https://release-assets.githubusercontent.com/a?b=1"));
        assertFalse(UpdateClient.trustedRedirect("http://release-assets.githubusercontent.com/a"));
        assertFalse(UpdateClient.trustedRedirect("https://release-assets.githubusercontent.com.example.org/a"));
        assertFalse(UpdateClient.trustedRedirect("https://a@objects.githubusercontent.com/a"));
    }

    @Test public void onlyAnExplicitEmptyPageConfirmsNoReleases() throws Exception {
        String beta = "<section data-release-anchor='release-v1.2.3-beta.1'>" +
                "<a href='/rayyu999/Pagefold/releases/tag/v1.2.3-beta.1'>Beta</a></section>";
        assertThrows(IOException.class, () -> Releases.fromPage(beta, false));
        assertThrows(IOException.class, () -> Releases.fromPage(beta + "<a rel='next'>Next</a>", false));
        assertThrows(IOException.class, () -> Releases.fromPage(beta.replace("-beta.1", ""), false));
        assertEquals("v1.2.3-beta.1", Releases.fromPage(beta, true).tag);
        assertNull(Releases.fromPage("<h2>There aren’t any releases here</h2>", false));
        assertNull(Releases.fromPage("<h2>There aren’t any releases here</h2>", true));
        assertThrows(IOException.class, () -> Releases.fromPage("<section>unavailable</section>", false));
    }

    @Test public void stableWinsApiTiesInEitherOrder() throws Exception {
        JSONObject beta = row("v1.0.0", true);
        JSONObject stable = row("1.0.0", false);
        assertEquals("1.0.0", Releases.fromApi(new JSONArray().put(beta).put(stable).toString(), true).tag);
        assertEquals("1.0.0", Releases.fromApi(new JSONArray().put(stable).put(beta).toString(), true).tag);
    }

    @Test public void stableWinsPageTiesInEitherOrder() throws Exception {
        String beta = "<section data-release-anchor='release-v1.0.0'>" +
                "<a href='/rayyu999/Pagefold/releases/tag/v1.0.0'>Beta</a>" +
                "<span class='Label--warning'>Pre-release</span></section>";
        String stable = "<section data-release-anchor='release-1.0.0'>" +
                "<a href='/rayyu999/Pagefold/releases/tag/1.0.0'>Stable</a>" +
                "<a href='/rayyu999/Pagefold/releases/latest'>Latest</a></section>";
        assertEquals("1.0.0", Releases.fromPage(beta + stable, true).tag);
        assertEquals("1.0.0", Releases.fromPage(stable + beta, true).tag);
    }

    @Test public void fallbackDigestMustBelongToExactAsset() throws Exception {
        Releases.Entry item = release(apk());
        String row = "<li><a href='/rayyu999/Pagefold/releases/download/" + TAG + "/" + NAME + "'>APK</a>"
                + "<clipboard-copy value='sha256:" + HASH + "'></clipboard-copy></li>";
        assertEquals(HASH, Releases.pageDigest(row, item));
        assertNull(Releases.pageDigest(row.replace("Pagefold-", "Another-"), item));
        assertNull(Releases.pageDigest(row.replace("</a>", "</a></li><li>"), item));
    }
}
