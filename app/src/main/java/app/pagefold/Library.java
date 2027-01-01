package app.pagefold;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import android.util.LruCache;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Library {
    static final String SAMPLES_INSTALLED = "samples.installed";
    private static final int MAX_COVER_EDGE = 640;
    private static final int MAX_INLINE_EDGE = 1600;
    private static final int MAX_SOURCE_EDGE = 8192;
    private final Context context;
    private final File folder;
    private final LruCache<String, Bitmap> covers;
    private final LruCache<String, Bitmap> inlineImages;
    final SharedPreferences prefs;

    Library(Context context) {
        this.context = context.getApplicationContext();
        folder = context.getDir("books", Context.MODE_PRIVATE);
        prefs = context.getSharedPreferences("pagefold", Context.MODE_PRIVATE);
        covers = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return value.getAllocationByteCount();
            }
        };
        inlineImages = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return value.getAllocationByteCount();
            }
        };
    }

    ReadingState state(String id) {
        return ReadingState.decode(prefs.getString("state." + id, ""));
    }

    void save(String id, ReadingState state, String chapter) {
        prefs.edit().putString("state." + id, state.encode()).putString("chapter." + id, chapter).apply();
    }

    ArrayList<Book> shelf() throws IOException {
        installSamples();
        ArrayList<Book> books = new ArrayList<>();
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".pf"));
        if (files == null) throw new IOException("无法读取本机书架");
        Map<String, Long> times = new HashMap<>();
        for (File file : files) {
            String name = file.getName();
            String id = name.substring(0, name.length() - 3);
            try (InputStream in = new AtomicFile(file).openRead()) {
                books.add(Book.read(id, in, false));
                times.put(id, state(id).opened);
            } catch (IOException ignored) {
                // One broken file must not block access to the rest of the library.
            }
        }
        books.sort(Comparator.<Book>comparingLong(b -> times.get(b.id)).reversed()
                .thenComparing(b -> b.id));
        int preload = Math.min(books.size(), 24);
        for (int i = 0; i < preload; i++) {
            String id = books.get(i).id;
            if (!Book.isSample(id) && covers.get(id) == null) loadCover(id);
        }
        return books;
    }

    static void validateDeletable(String id) throws IOException {
        if (id == null || !id.matches("[A-Za-z0-9_-]+")) throw new IOException("无效的书籍标识");
    }

    static void deleteBookFiles(File folder, String id) throws IOException {
        validateDeletable(id);
        for (String suffix : new String[]{".pf", ".pf.bak", ".pf.new", ".cover", ".cover.bak", ".cover.new"}) {
            File file = new File(folder, id + suffix);
            if (file.exists() && !file.delete()) throw new IOException("无法删除书籍文件");
        }
        File media = new File(folder, id + ".media");
        if (media.exists()) {
            File[] children = media.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (child.isFile() && !child.delete()) throw new IOException("无法删除书籍插图");
                }
            }
            if (!media.delete()) throw new IOException("无法删除书籍插图目录");
        }
    }

    static List<String> keysToRemove(String id, Map<String, ?> entries) {
        ArrayList<String> keys = new ArrayList<>();
        keys.add("state." + id);
        keys.add("chapter." + id);
        if (entries != null && id != null) {
            for (Map.Entry<String, ?> entry : entries.entrySet()) {
                String key = entry.getKey();
                if (key != null && key.startsWith("online.") && id.equals(entry.getValue())) {
                    keys.add(key);
                }
            }
        }
        return keys;
    }

    void delete(String id) throws IOException {
        validateDeletable(id);
        bookFile(id).delete();
        coverFile(id).delete();
        deleteBookFiles(folder, id);
        covers.remove(id);
        inlineImages.evictAll();
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : keysToRemove(id, prefs.getAll())) editor.remove(key);
        if (Book.isSample(id)) editor.putBoolean(SAMPLES_INSTALLED, true);
        if (!editor.commit()) editor.apply();
    }

    private AtomicFile bookFile(String id) {
        return new AtomicFile(new File(folder, id + ".pf"));
    }

    private AtomicFile coverFile(String id) {
        return new AtomicFile(new File(folder, id + ".cover"));
    }

    private File mediaDir(String id) {
        return new File(folder, id + ".media");
    }

    private void storeImages(String id, List<Book.Image> images) {
        if (images == null || images.isEmpty() || Book.isSample(id)) return;
        File dir = mediaDir(id);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        Set<String> written = new HashSet<>();
        for (Book.Image img : images) {
            if (img.bytes == null || img.bytes.length == 0 || !written.add(img.name)) continue;
            if (!img.name.matches("[A-Za-z0-9._-]+")) continue;
            File dest = new File(dir, img.name);
            Bitmap decoded = null, prepared = null;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.length, bounds);
                int w = bounds.outWidth, h = bounds.outHeight;
                if (w <= 0 || h <= 0 || w > MAX_SOURCE_EDGE || h > MAX_SOURCE_EDGE) continue;
                if (w <= MAX_INLINE_EDGE && h <= MAX_INLINE_EDGE && img.bytes.length <= 512 * 1024) {
                    AtomicFile target = new AtomicFile(dest);
                    FileOutputStream out = target.startWrite();
                    try {
                        out.write(img.bytes);
                        target.finishWrite(out);
                    } catch (IOException | RuntimeException e) {
                        target.failWrite(out);
                    }
                    continue;
                }
                int sample = 1;
                while (w / (sample * 2) >= MAX_INLINE_EDGE || h / (sample * 2) >= MAX_INLINE_EDGE) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                decoded = BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.length, opts);
                if (decoded == null) continue;
                float scale = Math.min(1f, Math.min(
                        (float) MAX_INLINE_EDGE / decoded.getWidth(),
                        (float) MAX_INLINE_EDGE / decoded.getHeight()));
                int tw = Math.max(1, Math.round(decoded.getWidth() * scale));
                int th = Math.max(1, Math.round(decoded.getHeight() * scale));
                boolean isPng = img.name.endsWith(".png");
                prepared = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(prepared);
                if (!isPng) canvas.drawColor(0xFFFFFFFF);
                canvas.drawBitmap(decoded, null, new Rect(0, 0, tw, th),
                        new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                AtomicFile target = new AtomicFile(dest);
                FileOutputStream out = target.startWrite();
                try {
                    boolean ok = isPng
                            ? prepared.compress(Bitmap.CompressFormat.PNG, 100, out)
                            : prepared.compress(Bitmap.CompressFormat.JPEG, 88, out);
                    if (!ok) throw new IOException("插图编码失败");
                    target.finishWrite(out);
                } catch (IOException | RuntimeException e) {
                    target.failWrite(out);
                }
            } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            } finally {
                if (prepared != null) prepared.recycle();
                if (decoded != null) decoded.recycle();
            }
        }
    }

    Bitmap inlineImage(String bookId, String imageName, int reqWidth, int reqHeight) {
        if (bookId == null || imageName == null || !imageName.matches("[A-Za-z0-9._-]+")) return null;
        String key = bookId + "/" + imageName;
        Bitmap cached = inlineImages.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        File file = new File(mediaDir(bookId), imageName);
        if (!file.isFile()) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int targetW = Math.max(256, reqWidth);
            int targetH = Math.max(256, reqHeight);
            int sample = 1;
            while (w / (sample * 2) >= targetW && h / (sample * 2) >= targetH) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            if (bmp != null) inlineImages.put(key, bmp);
            return bmp;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    Bitmap fullInlineImage(String bookId, String imageName) {
        if (bookId == null || imageName == null || !imageName.matches("[A-Za-z0-9._-]+")) return null;
        File file = new File(mediaDir(bookId), imageName);
        if (!file.isFile()) return null;
        try {
            return BitmapFactory.decodeFile(file.getAbsolutePath());
        } catch (RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    private void storeCover(String id, byte[] raw) {
        if (raw == null || raw.length == 0 || Book.isSample(id)) return;
        Bitmap decoded = null;
        Bitmap prepared = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0 || w > MAX_SOURCE_EDGE || h > MAX_SOURCE_EDGE) return;
            int sample = 1;
            while (w / (sample * 2) >= MAX_COVER_EDGE || h / (sample * 2) >= MAX_COVER_EDGE) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            decoded = BitmapFactory.decodeByteArray(raw, 0, raw.length, options);
            if (decoded == null) return;
            float scale = Math.min(1f, Math.min(
                    (float) MAX_COVER_EDGE / decoded.getWidth(),
                    (float) MAX_COVER_EDGE / decoded.getHeight()));
            int tw = Math.max(1, Math.round(decoded.getWidth() * scale));
            int th = Math.max(1, Math.round(decoded.getHeight() * scale));
            prepared = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(prepared);
            canvas.drawColor(0xFFFFFFFF);
            canvas.drawBitmap(decoded, null, new Rect(0, 0, tw, th),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            AtomicFile target = coverFile(id);
            FileOutputStream output = target.startWrite();
            try {
                if (!prepared.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                    throw new IOException("封面编码失败");
                }
                target.finishWrite(output);
            } catch (IOException | RuntimeException e) {
                target.failWrite(output);
                throw e;
            }
            covers.put(id, prepared);
            prepared = null;
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            if (prepared != null) prepared.recycle();
        } finally {
            if (decoded != null) decoded.recycle();
        }
    }

    private Bitmap loadCover(String id) {
        AtomicFile file = coverFile(id);
        if (!file.getBaseFile().isFile()) return null;
        try (InputStream in = file.openRead()) {
            Bitmap bitmap = BitmapFactory.decodeStream(in);
            if (bitmap != null) covers.put(id, bitmap);
            return bitmap;
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    Bitmap cover(String id) {
        if (Book.isSample(id)) return null;
        Bitmap cached = covers.get(id);
        if (cached != null) return cached;
        return loadCover(id);
    }

    Book open(String id) throws IOException {
        Book book;
        try (InputStream in = bookFile(id).openRead()) {
            book = Book.read(id, in, true);
        }
        if (BookImporter.needsChapterRepair(book)) {
            List<Book.Chapter> repaired = BookImporter.repairChapters(book.text, book.title, book.chapters);
            if (repaired != null) {
                Book upgraded = new Book(book.id, book.title, book.author, book.text, repaired, book.images, book.subheadings, null);
                try { store(upgraded); } catch (IOException ignored) { }
                return upgraded;
            }
        }
        return book;
    }

    private void store(Book book) throws IOException {
        AtomicFile target = bookFile(book.id);
        FileOutputStream output = target.startWrite();
        try {
            book.write(output);
            target.finishWrite(output);
        } catch (IOException | RuntimeException e) {
            target.failWrite(output);
            throw e;
        }
    }

    Book importBook(Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String name = null;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "未命名";
        if (!name.contains(".")) {
            String mime = resolver.getType(uri);
            if ("application/epub+zip".equals(mime)) name += ".epub";
            if ("text/plain".equals(mime)) name += ".txt";
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".epub") && !lower.endsWith(".txt")) throw new IOException("请选择 TXT 或 EPUB 文件");
        int max = lower.endsWith(".epub") ? 32 : 8;
        File tmp = File.createTempFile("import-", ".part", context.getCacheDir());
        try {
            try (InputStream input = resolver.openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                if (input == null) throw new IOException("无法打开所选文件");
                byte[] buffer = new byte[32768];
                int total = 0;
                for (int n; (n = input.read(buffer)) >= 0;) {
                    total += n;
                    if (total > max * BookImporter.MIB) throw new IOException("文件不能超过 " + max + " MiB");
                    out.write(buffer, 0, n);
                }
            }
            return add(BookImporter.read(tmp, name));
        } finally {
            tmp.delete();
        }
    }

    private static boolean sameChapters(List<Book.Chapter> a, List<Book.Chapter> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).start != b.get(i).start || a.get(i).level != b.get(i).level
                    || !a.get(i).title.equals(b.get(i).title)) return false;
        }
        return true;
    }

    private Book add(Book book) throws IOException {
        if (bookFile(book.id).getBaseFile().exists()) {
            try {
                Book existing;
                try (InputStream in = bookFile(book.id).openRead()) {
                    existing = Book.read(book.id, in, true);
                }
                if (book.cover != null && !coverFile(book.id).getBaseFile().exists()) {
                    storeCover(book.id, book.cover);
                }
                boolean upgradeImages = existing.images.isEmpty() && !book.images.isEmpty();
                boolean upgradeSubheadings = existing.subheadings.length == 0 && book.subheadings.length > 0;
                if (upgradeImages || upgradeSubheadings || (!BookImporter.hasDegenerateChapters(book.chapters, book.title)
                        && !sameChapters(existing.chapters, book.chapters))) {
                    store(book);
                    if (!book.images.isEmpty()) storeImages(book.id, book.images);
                    return book;
                }
                return open(book.id);
            } catch (IOException ignored) { /* Repair damaged copy. */ }
        }
        store(book);
        if (book.cover != null) storeCover(book.id, book.cover);
        if (!book.images.isEmpty()) storeImages(book.id, book.images);
        return book;
    }

    String onlineId(OnlineBooks.Entry entry) {
        return prefs.getString("online." + entry.key, null);
    }

    Book openOnline(OnlineBooks.Entry entry) {
        String id = onlineId(entry);
        if (id == null) return null;
        try {
            return open(id);
        } catch (IOException corrupt) {
            prefs.edit().remove("online." + entry.key).apply();
            return null;
        }
    }

    Book addOnline(OnlineBooks.Entry entry, Book book) throws IOException {
        // All activities commit on MainActivity.IO. Another window may have finished first.
        Book existing = openOnline(entry);
        if (existing != null) return existing;
        Book saved = add(book);
        // Two exports of the same Wiki page may differ in their ZIP timestamps.
        prefs.edit().putString("online." + entry.key, saved.id).apply();
        return saved;
    }

    private void installSamples() throws IOException {
        if (prefs.getBoolean(SAMPLES_INSTALLED, false)) return;
        String[] names = context.getAssets().list("samples");
        if (names == null) return;
        for (String name : names) {
            if (!name.endsWith(".txt")) continue;
            String id = "sample-" + name.substring(0, name.length() - 4);
            if (bookFile(id).getBaseFile().isFile()) continue;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open("samples/" + name), StandardCharsets.UTF_8))) {
                String title = in.readLine(), author = in.readLine();
                StringBuilder content = new StringBuilder();
                for (String line; (line = in.readLine()) != null;) content.append(line).append('\n');
                store(BookImporter.plain(id, title, author, content.toString()));
            }
        }
        prefs.edit().putBoolean(SAMPLES_INSTALLED, true).apply();
    }
}
