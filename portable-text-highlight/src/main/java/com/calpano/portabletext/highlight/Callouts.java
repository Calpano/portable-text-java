package com.calpano.portabletext.highlight;

import java.util.ArrayList;
import java.util.List;

/** The callouts of a listing: {@code <1>} at the end of a line, behind the mark of a line comment or not. */
public final class Callouts {

    private static final String[] COMMENTS = {"//", "#", "--", ";;", "%"};

    private Callouts() {}

    /**
     * A line of a listing.
     *
     * @param code    the line without its callouts, the comment's mark and the space before them: a start of the line
     * @param numbers the callouts' numbers, in order; null for a line without callouts
     */
    public record Line(String code, List<String> numbers) {}

    /** The lines of {@code code}, cut at each {@code \n}: one at least. */
    public static List<Line> lines(String code) {
        List<Line> out = new ArrayList<>();
        int from = 0;
        for (int at = code.indexOf('\n'); at >= 0; at = code.indexOf('\n', from)) {
            out.add(line(code.substring(from, at)));
            from = at + 1;
        }
        out.add(line(code.substring(from)));
        return out;
    }

    private static Line line(String line) {
        List<String> numbers = new ArrayList<>();
        int start = line.length();
        boolean any = false;
        while (true) {
            int end = spaceBefore(line, start);
            int open = end == 0 || line.charAt(end - 1) != '>' ? -1 : line.lastIndexOf('<', end - 1);
            if (open < 0) break;
            String inner = line.substring(open + 1, end - 1);
            if (!inner.equals(".") && !digits(inner)) break;
            if (!inner.equals(".")) numbers.add(0, inner);
            any = true;
            start = open;
        }
        if (!any) return new Line(line, null);
        start = spaceBefore(line, start);
        for (String mark : COMMENTS) {
            if (line.startsWith(mark, start - mark.length())) {
                start = spaceBefore(line, start - mark.length());
                break;
            }
        }
        return new Line(line.substring(0, start), numbers);
    }

    private static boolean digits(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return !s.isEmpty();
    }

    /** Where the white space that ends at {@code end} starts. */
    private static int spaceBefore(String s, int end) {
        while (end > 0 && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) >= '\t' && s.charAt(end - 1) <= '\r')) end--;
        return end;
    }
}
