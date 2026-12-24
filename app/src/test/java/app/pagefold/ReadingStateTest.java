package app.pagefold;

import static org.junit.Assert.*;
import java.io.*;
import java.util.Arrays;
import org.junit.Test;

public class ReadingStateTest {
    @Test public void remembersOriginalAnchorsAcrossRepagination() {
        ReadingState state = new ReadingState();
        state.visit(112, 155, 600);
        state.folds.add(112);
        state.folds.add(160);
        ReadingState restored = ReadingState.decode(state.encode());
        assertEquals(112, restored.offset);
        assertEquals(18, restored.percent);
        assertEquals(Integer.valueOf(112), restored.foldIn(100, 160));
        assertNull(restored.foldIn(113, 160));
        restored.visit(160, 200, 600);
        assertEquals(Integer.valueOf(160), restored.foldIn(100, 200));
        restored.folds.remove(112);
        assertEquals(Integer.valueOf(160), restored.foldIn(100, 200));
        restored.visit(500, 600, 600);
        assertEquals(100, restored.percent);
        restored.visit(0, 110, 600);
        assertEquals(0, restored.percent);
    }

    @Test public void savesBookAndFindsExactChapterBoundary() throws Exception {
        Book original = new Book("one", "星光", "林", "甲乙丙丁", Arrays.asList(
                new Book.Chapter("开头", 0), new Book.Chapter("结尾", 2)));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        original.write(bytes);
        Book copy = Book.read("one", new ByteArrayInputStream(bytes.toByteArray()), true);
        assertEquals("星光", copy.title);
        assertEquals("甲乙丙丁", copy.text);
        assertEquals(0, copy.chapterAt(1));
        assertEquals(1, copy.chapterAt(2));
        assertEquals("结尾", copy.chapters.get(1).title);
        Book header = Book.read("one", new ByteArrayInputStream(bytes.toByteArray()), false);
        assertEquals("林", header.author);
        assertEquals(4, header.length);
        assertNull(header.text);
    }

    @Test public void blockBoundaryPreservesSupplementaryCharacters() {
        String text = "海".repeat(8191) + "🌊" + "风".repeat(3000);
        Book book = new Book("two", "海", "", text, Arrays.asList(new Book.Chapter("章", 0)));
        int[] offsets = book.blocks();
        assertTrue(offsets.length > 2);
        assertEquals(0, offsets[0]);
        assertEquals(text.length(), offsets[offsets.length - 1]);
        for (int i = 1; i < offsets.length; i++) {
            assertTrue(offsets[i] > offsets[i-1]);
            if (offsets[i] < text.length()) {
                assertFalse(Character.isLowSurrogate(text.charAt(offsets[i])));
            }
        }
    }
}
