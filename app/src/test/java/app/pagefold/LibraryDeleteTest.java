package app.pagefold;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LibraryDeleteTest {
    private static final String HASH_ID = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void identifiesBuiltInSampleBooks() {
        assertTrue(Book.isSample("sample-01"));
        assertTrue(Book.isSample("sample-06"));
        assertFalse(Book.isSample(HASH_ID));
        assertFalse(Book.isSample(""));
        assertFalse(Book.isSample(null));

        Book sample = new Book("sample-01", "样书", "作者", "正文",
                Collections.singletonList(new Book.Chapter("章", 0)));
        Book imported = new Book(HASH_ID, "导入", "作者", "正文",
                Collections.singletonList(new Book.Chapter("章", 0)));
        assertTrue(sample.isSample());
        assertFalse(imported.isSample());
    }

    @Test public void rejectsInvalidIdsAndAllowsSamplesForDeletion() throws IOException {
        for (String id : new String[]{null, "", "../book", "a/b", "a\\b", "book.pf"}) {
            assertThrows(String.valueOf(id), IOException.class, () -> Library.validateDeletable(id));
        }
        Library.validateDeletable("sample-01");
        Library.validateDeletable("sample-06");
        Library.validateDeletable(HASH_ID);
        Library.validateDeletable("book_1-2");
    }

    @Test public void deletesOnlyTargetBookFilesIncludingSamples() throws IOException {
        File folder = temp.newFolder("books");
        File target = new File(folder, HASH_ID + ".pf");
        File bak = new File(folder, HASH_ID + ".pf.bak");
        File fresh = new File(folder, HASH_ID + ".pf.new");
        File cover = new File(folder, HASH_ID + ".cover");
        File coverBak = new File(folder, HASH_ID + ".cover.bak");
        File coverFresh = new File(folder, HASH_ID + ".cover.new");
        File other = new File(folder, "otherbook123.pf");
        File otherCover = new File(folder, "otherbook123.cover");
        File sample = new File(folder, "sample-01.pf");
        File sampleTwo = new File(folder, "sample-02.pf");
        File media = new File(folder, HASH_ID + ".media");
        File mediaImg = new File(media, "img-0.png");
        File otherMedia = new File(folder, "otherbook123.media");
        File otherImg = new File(otherMedia, "img-0.jpg");
        assertTrue(media.mkdirs());
        assertTrue(otherMedia.mkdirs());
        for (File file : new File[]{target, bak, fresh, cover, coverBak, coverFresh, other, otherCover, sample, sampleTwo, mediaImg, otherImg}) {
            assertTrue(file.createNewFile());
        }

        Library.deleteBookFiles(folder, HASH_ID);
        assertFalse(target.exists());
        assertFalse(bak.exists());
        assertFalse(fresh.exists());
        assertFalse(cover.exists());
        assertFalse(coverBak.exists());
        assertFalse(coverFresh.exists());
        assertFalse(mediaImg.exists());
        assertFalse(media.exists());
        assertTrue(other.exists());
        assertTrue(otherCover.exists());
        assertTrue(otherImg.exists());
        assertTrue(sample.exists());
        assertTrue(sampleTwo.exists());

        // Deleting an already-absent book is idempotent.
        Library.deleteBookFiles(folder, HASH_ID);

        Library.deleteBookFiles(folder, "sample-01");
        assertFalse(sample.exists());
        assertTrue(sampleTwo.exists());
        assertTrue(other.exists());
    }

    @Test public void collectsOnlyPreferencesBelongingToDeletedBook() {
        Map<String, Object> entries = new HashMap<>();
        entries.put("state." + HASH_ID, "10,5,100");
        entries.put("chapter." + HASH_ID, "第一章");
        entries.put("online.ws.zh.1", HASH_ID);
        entries.put("online.cs.abc", HASH_ID);
        entries.put("state.other", "20,10,200");
        entries.put("chapter.other", "第二章");
        entries.put("online.ws.zh.2", "other");
        entries.put("online.null", null);
        entries.put("theme", 1);
        entries.put("size", 20);
        entries.put("spacing", 1);
        entries.put("font", 0);
        entries.put("preview", true);
        entries.put("opds.libraries", "[]");

        Set<String> removed = new HashSet<>(Library.keysToRemove(HASH_ID, entries));
        Set<String> expected = new HashSet<>(Arrays.asList(
                "state." + HASH_ID, "chapter." + HASH_ID, "online.ws.zh.1", "online.cs.abc"));
        assertEquals(expected, removed);

        assertEquals(new HashSet<>(Arrays.asList("state." + HASH_ID, "chapter." + HASH_ID)),
                new HashSet<>(Library.keysToRemove(HASH_ID, null)));
    }
}
