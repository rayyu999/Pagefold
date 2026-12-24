package app.pagefold;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.AtomicFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Library {
    private final Context context;
    private final File folder;
    final SharedPreferences prefs;

    Library(Context context) {
        this.context = context.getApplicationContext();
        folder = context.getDir("books", Context.MODE_PRIVATE);
        prefs = context.getSharedPreferences("pagefold", Context.MODE_PRIVATE);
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
        return books;
    }

    private AtomicFile bookFile(String id) {
        return new AtomicFile(new File(folder, id + ".pf"));
    }

    Book open(String id) throws IOException {
        try (InputStream in = bookFile(id).openRead()) {
            return Book.read(id, in, true);
        }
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

    private Book add(Book book) throws IOException {
        if (bookFile(book.id).getBaseFile().exists()) {
            try { return open(book.id); } catch (IOException ignored) { /* Repair damaged copy. */ }
        }
        store(book);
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
    }
}
