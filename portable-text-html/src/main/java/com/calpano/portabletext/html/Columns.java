package com.calpano.portabletext.html;

/** Which column each cell of a table is in, where cells reach over several columns and rows. */
final class Columns {

    static final int MOST_ACROSS = 1000;
    static final int MOST_DOWN = 65534;
    /** Further to the right, cells follow one another as if none reached down. */
    private static final int WIDEST = 4096;

    /** By column, the first row that no cell from above reaches into. */
    private int[] free = new int[16];
    private int row = -1;
    private int column;

    void nextRow() {
        row++;
        column = 0;
    }

    /** The column of the next cell of the row. */
    int add(int across, int down) {
        while (column < free.length && free[column] > row) column++;
        int at = column;
        column += across;
        if (down > 1) {
            int end = Math.min(column, WIDEST);
            if (end > free.length) {
                int[] more = new int[Math.min(WIDEST, Math.max(end, 2 * free.length))];
                System.arraycopy(free, 0, more, 0, free.length);
                free = more;
            }
            for (int i = at; i < end; i++) free[i] = Math.max(free[i], row + down);
        }
        return at;
    }
}
