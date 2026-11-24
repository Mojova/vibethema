package com.vibethema.service.pdf.mse;

import com.vibethema.service.pdf.mse.MseCharmPages.Line;
import java.util.List;

final class MseCharmDescription {
    private MseCharmDescription() {}

    static String format(List<Line> lines) {
        StringBuilder text = new StringBuilder();
        Line previous = null;
        for (Line line : lines) {
            if (previous != null) {
                String next = line.text();
                if (previous.text().endsWith("-") && Character.isLetter(next.charAt(0))) {
                    // A capital in a wrapped compound name marks a printed hyphen.
                    if (Character.isLowerCase(next.charAt(0))) text.setLength(text.length() - 1);
                } else if (startsParagraph(previous, line)) {
                    text.append("\n\n");
                } else {
                    text.append(' ');
                }
            }
            text.append(line.text());
            previous = line;
        }
        return text.toString();
    }

    private static boolean startsParagraph(Line previous, Line line) {
        if (line.sameColumn(previous)) return !line.continues(previous);
        // The columns have a 230-point measure. A short line ending in sentence
        // punctuation is the last line of a paragraph at a column or page break.
        float columnRight = previous.isRightColumn() ? 542 : 302;
        char ending = previous.text().charAt(previous.text().length() - 1);
        return columnRight - previous.right() > 25 && ".!?".indexOf(ending) >= 0;
    }
}
