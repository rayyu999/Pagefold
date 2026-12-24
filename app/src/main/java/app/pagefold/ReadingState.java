package app.pagefold;

import java.util.TreeSet;

final class ReadingState {
    int offset, percent;
    long opened;
    final TreeSet<Integer> folds = new TreeSet<>();

    void visit(int anchor, int pageEnd, int length) {
        offset = Math.max(0, Math.min(anchor, length - 1));
        percent = pageEnd >= length ? 100 : (int) (100L * offset / length);
        opened = System.currentTimeMillis();
    }

    Integer foldIn(int start, int end) {
        if (offset >= start && offset < end && folds.contains(offset)) return offset;
        Integer next = folds.ceiling(start);
        return next != null && next < end ? next : null;
    }

    String encode() {
        StringBuilder data = new StringBuilder().append(offset).append(',').append(percent)
                .append(',').append(opened);
        for (Integer fold : folds) data.append(',').append(fold);
        return data.toString();
    }

    static ReadingState decode(String encoded) {
        ReadingState state = new ReadingState();
        if (encoded == null || encoded.isEmpty()) return state;
        try {
            String[] parts = encoded.split(",");
            state.offset = Integer.parseInt(parts[0]);
            state.percent = Integer.parseInt(parts[1]);
            state.opened = Long.parseLong(parts[2]);
            for (int i = 3; i < parts.length; i++) state.folds.add(Integer.valueOf(parts[i]));
        } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
            return new ReadingState();
        }
        return state;
    }
}
