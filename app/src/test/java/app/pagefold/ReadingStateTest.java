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

    @Test public void readsLegacyV1AndPersistsV2ChapterLevelsAndInfersDisplayHierarchy() throws Exception {
        // Legacy v1 format without level bytes still loads cleanly.
        ByteArrayOutputStream v1 = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(v1);
        out.writeInt(1);
        out.writeUTF("旧书");
        out.writeUTF("作者");
        out.writeInt(6);
        out.writeInt(2);
        out.writeUTF("第一部分 总论");
        out.writeInt(0);
        out.writeUTF("第1章 开篇");
        out.writeInt(3);
        out.write("甲乙丙丁戊己".getBytes("UTF-8"));
        out.flush();
        Book legacy = Book.read("v1", new ByteArrayInputStream(v1.toByteArray()), true);
        assertEquals(2, legacy.chapters.size());
        assertEquals(0, legacy.chapters.get(0).level);
        assertEquals(0, legacy.chapters.get(1).level);

        // V2 format preserves explicit levels across round-trip.
        Book v2 = new Book("v2", "新书", "作者", "甲乙丙丁戊己", Arrays.asList(
                new Book.Chapter("第一部分 总论", 0, 0),
                new Book.Chapter("第1章 开篇", 2, 1),
                new Book.Chapter("1.1 细节", 4, 2)));
        ByteArrayOutputStream v2Bytes = new ByteArrayOutputStream();
        v2.write(v2Bytes);
        Book v2Copy = Book.read("v2", new ByteArrayInputStream(v2Bytes.toByteArray()), true);
        assertArrayEquals(new int[]{0, 1, 2}, Book.displayLevels(v2Copy.chapters));

        // Flat TOC with parts + chapters + subsections + front/back matter infers clean indentation.
        int[] inferred = Book.displayLevels(Arrays.asList(
                new Book.Chapter("译者序", 0),
                new Book.Chapter("第一部分 投资前的准备", 10),
                new Book.Chapter("第1章 成为选股者", 20),
                new Book.Chapter("随机漫步理论反思", 30),
                new Book.Chapter("第三部分 长期投资", 40),
                new Book.Chapter("第16章 构建投资组合", 50),
                new Book.Chapter("后记", 60)));
        assertArrayEquals(new int[]{0, 0, 1, 2, 0, 1, 0}, inferred);

        // Flat TOC with only chapters stays unindented.
        int[] flat = Book.displayLevels(Arrays.asList(
                new Book.Chapter("第一章 退潮之后", 0),
                new Book.Chapter("第二章 折角", 10),
                new Book.Chapter("第三章 涨潮之前", 20)));
        assertArrayEquals(new int[]{0, 0, 0}, flat);
    }
}
