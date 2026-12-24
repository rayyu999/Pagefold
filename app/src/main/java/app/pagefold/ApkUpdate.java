package app.pagefold;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

final class ApkUpdate {
    private final Context context;
    private final File directory;

    ApkUpdate(Context context) {
        this.context = context.getApplicationContext();
        directory = new File(context.getCacheDir(), "pagefold-updates");
    }

    private File file(Releases.Entry release) { return new File(directory, release.asset.name); }

    File prepare(Releases.Entry release, UpdateClient client) throws IOException {
        if (release.asset == null || !release.newerThan(BuildConfig.VERSION_NAME)) {
            throw new IOException("版本不适用");
        }
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法创建更新缓存");
        File apk = file(release);
        if (apk.isFile()) {
            try (InputStream in = new FileInputStream(apk)) {
                UpdateClient.copyVerified(in, new OutputStream() {
                    @Override public void write(int b) {}
                    @Override public void write(byte[] b, int off, int len) {}
                }, release.asset);
                inspect(apk, release.version);
                return apk;
            } catch (InterruptedIOException interrupted) {
                throw interrupted;
            } catch (IOException error) {
                apk.delete();
                throw error;
            }
        }

        File temp = File.createTempFile("incoming-", ".apk", directory);
        try {
            client.download(release.asset, temp);
            inspect(temp, release.version);
            Files.move(temp.toPath(), apk.toPath(), StandardCopyOption.REPLACE_EXISTING);
            File[] obsolete = directory.listFiles((dir, name) -> name.startsWith("Pagefold-")
                    && name.endsWith(".apk") && !name.equals(apk.getName()));
            if (obsolete != null) for (File old : obsolete) old.delete();
            return apk;
        } finally {
            temp.delete();
        }
    }

    private void inspect(File apk, String expected) throws IOException {
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageManager pm = context.getPackageManager();
        try {
            PackageInfo installed = pm.getPackageInfo(context.getPackageName(), flags);
            PackageInfo next = pm.getPackageArchiveInfo(apk.getPath(), flags);
            Set<Signature> trusted = signers(installed);
            if (next == null || !installed.packageName.equals(next.packageName)
                    || !expected.equals(next.versionName) || code(next) <= code(installed)
                    || trusted.isEmpty() || !trusted.equals(signers(next))) {
                throw new IOException("安装包或签名不匹配");
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            throw new IOException("安装包无法验证", e);
        }
    }

    private static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static Set<Signature> signers(PackageInfo info) {
        Signature[] signatures = Build.VERSION.SDK_INT < 28 ? info.signatures
                : info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        return signatures == null ? Collections.emptySet() : new HashSet<>(Arrays.asList(signatures));
    }

    static boolean launch(Activity host, File file) {
        if (!host.getPackageManager().canRequestPackageInstalls()) {
            host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + host.getPackageName())));
            return false;
        }
        Uri uri = FileProvider.getUriForFile(host, host.getPackageName() + ".updates", file);
        host.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        return true;
    }
}
