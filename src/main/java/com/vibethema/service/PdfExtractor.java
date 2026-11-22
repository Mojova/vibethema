package com.vibethema.service;

import com.vibethema.service.pdf.core.CoreAnimaExtractor;
import com.vibethema.service.pdf.core.CoreArtifactExtractor;
import com.vibethema.service.pdf.core.CoreCharmExtractor;
import com.vibethema.service.pdf.core.CoreCharmKeywordExtractor;
import com.vibethema.service.pdf.core.CoreEquipmentExtractor;
import com.vibethema.service.pdf.core.CoreMeritExtractor;
import com.vibethema.service.pdf.core.CoreSpellExtractor;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

public class PdfExtractor {
    // PDFBox numbers the cover as page one, so these differ from printed page numbers.
    private record PageRange(int first, int last) {}

    private static final PageRange CHARMS = new PageRange(250, 466);
    private static final PageRange SORCERY = new PageRange(470, 495);
    private static final PageRange EQUIPMENT = new PageRange(581, 602);
    private static final PageRange NAMED_ARTIFACTS = new PageRange(615, 630);
    private static final PageRange MERITS = new PageRange(157, 168);
    private static final PageRange ANIMA = new PageRange(176, 178);
    private static final PageRange CHARM_KEYWORDS = new PageRange(250, 260);
    private static final PageRange MARTIAL_ARTS_KEYWORDS = new PageRange(426, 428);

    public void extractAll(File pdfFile, ImportContext context, Consumer<Double> progressCallback)
            throws IOException {
        SourceInstaller.install(
                context,
                staging -> {
                    try (PDDocument document = Loader.loadPDF(pdfFile)) {
                        validateCorePdf(document);
                        extractCore(document, context.sourceId(), staging, progressCallback);
                    }
                    CoreCatalogLayout.requireComplete(staging);
                });
        reportProgress(progressCallback, 1.0);
    }

    private void extractCore(
            PDDocument document, String sourceId, Path output, Consumer<Double> progressCallback)
            throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();

        reportProgress(progressCallback, 0.1);
        var solarCharmIds =
                new CoreCharmExtractor(sourceId, output)
                        .extractAndSave(readPages(document, stripper, CHARMS));

        reportProgress(progressCallback, 0.5);
        new CoreSpellExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, SORCERY));

        reportProgress(progressCallback, 0.8);
        new CoreEquipmentExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, EQUIPMENT));

        PDFTextStripper artifactStripper = new PDFTextStripper();
        artifactStripper.setParagraphStart("\n");
        new CoreArtifactExtractor()
                .extractAndSave(
                        readPages(document, artifactStripper, NAMED_ARTIFACTS),
                        sourceId,
                        output,
                        solarCharmIds);

        reportProgress(progressCallback, 0.9);
        new CoreMeritExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, MERITS));

        reportProgress(progressCallback, 0.95);
        new CoreAnimaExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, ANIMA));

        String generalKeywords = readPages(document, stripper, CHARM_KEYWORDS);
        String martialArtsKeywords = readPages(document, stripper, MARTIAL_ARTS_KEYWORDS);
        new CoreCharmKeywordExtractor()
                .extractAndSave(generalKeywords + "\n" + martialArtsKeywords, output);
    }

    private static String readPages(PDDocument document, PDFTextStripper stripper, PageRange pages)
            throws IOException {
        stripper.setStartPage(pages.first());
        stripper.setEndPage(pages.last());
        return stripper.getText(document);
    }

    private static void reportProgress(Consumer<Double> callback, double progress) {
        if (callback != null) callback.accept(progress);
    }

    /** Reject PDFs that do not resemble the Core book before creating any import output. */
    static void validateCorePdf(PDDocument document) throws IOException {
        if (document.getNumberOfPages() < NAMED_ARTIFACTS.last()) {
            throw new IOException(
                    "This PDF is too short to be the Exalted 3rd Edition Core book. "
                            + "Please select the complete Core PDF.");
        }

        PDFTextStripper stripper = new PDFTextStripper();
        requireMarker(document, stripper, CHARMS, "Charms");
        requireMarker(document, stripper, SORCERY, "Sorcery");
        requireMarker(document, stripper, EQUIPMENT, "weapons");
        requireMarker(document, stripper, MERITS, "Merits");
    }

    private static void requireMarker(
            PDDocument document, PDFTextStripper stripper, PageRange pages, String marker)
            throws IOException {
        String text = readPages(document, stripper, pages).toLowerCase(Locale.ROOT);
        if (!text.contains(marker.toLowerCase(Locale.ROOT))) {
            throw new IOException(
                    "This PDF does not appear to be the Exalted 3rd Edition Core book "
                            + "(expected the "
                            + marker
                            + " section). "
                            + "Please select the complete Core PDF.");
        }
    }
}
