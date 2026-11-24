package com.vibethema.service.pdf.core;

import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.BookPdfImporter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

public final class CoreBookImporter implements BookPdfImporter {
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

    @Override
    public String sourceId() {
        return SourceManifest.CORE_SOURCE_ID;
    }

    @Override
    public String displayName() {
        return SourceManifest.CORE_DISPLAY_NAME;
    }

    @Override
    public SourceManifest createManifest() {
        return SourceManifest.coreBook();
    }

    @Override
    public void extract(
            PDDocument document,
            Path output,
            Map<String, Path> dependencies,
            DoubleConsumer progress)
            throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        String sourceId = sourceId();

        progress.accept(0.1);
        var solarCharmIds =
                new CoreCharmExtractor(sourceId, output)
                        .extractAndSave(readPages(document, stripper, CHARMS));

        progress.accept(0.5);
        new CoreSpellExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, SORCERY));

        progress.accept(0.8);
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

        progress.accept(0.9);
        new CoreMeritExtractor(sourceId, output)
                .extractAndSave(readPages(document, stripper, MERITS));

        progress.accept(0.95);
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

    @Override
    public void validateCatalog(Path sourceDirectory) throws IOException {
        CoreCatalogLayout.requireComplete(sourceDirectory);
    }

    @Override
    public void validatePdf(PDDocument document) throws IOException {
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
