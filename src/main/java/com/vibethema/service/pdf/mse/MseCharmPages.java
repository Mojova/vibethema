package com.vibethema.service.pdf.mse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/** Reads the supplement's two-column layout in physical reading order. */
final class MseCharmPages extends PDFTextStripper {
    private static final int FIRST_PDF_PAGE = 6;
    static final int LAST_PDF_PAGE = 40;
    private static final float GUTTER = 300;

    record Line(int page, float x, float y, float right, float size, String font, String text) {
        boolean isRightColumn() {
            return x > GUTTER;
        }

        boolean sameColumn(Line previous) {
            return page == previous.page && isRightColumn() == previous.isRightColumn();
        }

        boolean continues(Line previous) {
            return sameColumn(previous) && y - previous.y < 17;
        }

        boolean isTitle() {
            return size == 10 && font.endsWith("MercuryTextG2-Semibold");
        }

        boolean isHeading() {
            return font.endsWith("Envision-Roman");
        }

        boolean isCommentary() {
            return size == 9
                    && text.startsWith("On ")
                    && (font.endsWith("MercuryTextG2-Semibold")
                            || font.endsWith("MercuryTextG2-Bold"));
        }
    }

    private final List<Line> lines = new ArrayList<>();

    private MseCharmPages() throws IOException {
        setStartPage(FIRST_PDF_PAGE);
        setEndPage(LAST_PDF_PAGE);
    }

    static List<Line> read(PDDocument document) throws IOException {
        var stripper = new MseCharmPages();
        stripper.getText(document);
        return stripper.lines.stream()
                .sorted(
                        Comparator.comparingInt(Line::page)
                                .thenComparing(Line::isRightColumn)
                                .thenComparing(Line::y)
                                .thenComparing(Line::x))
                .toList();
    }

    @Override
    protected void writeString(String text, List<TextPosition> positions) {
        if (text.isBlank() || positions.isEmpty()) return;
        TextPosition first = positions.getFirst();
        float y = first.getYDirAdj();
        if (y < 55 || y > 740) return; // Running headers and folios.
        TextPosition last = positions.getLast();
        lines.add(
                new Line(
                        getCurrentPageNo() - 1,
                        first.getXDirAdj(),
                        y,
                        last.getXDirAdj() + last.getWidthDirAdj(),
                        first.getFontSizeInPt(),
                        first.getFont().getName(),
                        text.strip()));
    }
}
