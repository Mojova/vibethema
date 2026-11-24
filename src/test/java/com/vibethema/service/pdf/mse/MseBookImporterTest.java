package com.vibethema.service.pdf.mse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.vibethema.service.CharmDataService;
import com.vibethema.service.PdfExtractor;
import com.vibethema.service.SourceManifest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MseBookImporterTest {
    private static final String TITLE = "Miracles of the Solar Exalted";
    private static final String SOURCE_ID = MseBookImporter.SOURCE_ID;
    private static final String KEYWORDS_FILE = "charms/keywords.json";

    @TempDir Path directory;

    @Test
    void readsDefinitionFromPrintedPageFiveAndStopsBeforeCommentary() throws IOException {
        Path pdf =
                createPdf(
                        TITLE,
                        List.of(
                                "New Keyword: Apocryphal: The key-",
                                "word describes an optional non-canonical rule.",
                                "On the Apocryphal Keyword",
                                "This commentary belongs outside the definition."));

        var extractor = new PdfExtractor();
        Path root = directory.resolve("official");
        extractor.importBook(pdf, SOURCE_ID, root, null);

        assertTrue(extractor.isInstalled(SOURCE_ID, root));
        var manifest = SourceManifest.readFrom(root.resolve(SOURCE_ID));
        assertEquals(TITLE, manifest.displayName);
        assertEquals(List.of("SOLAR"), manifest.exaltTypes);
        assertEquals("The keyword describes an optional non-canonical rule.", loadDefinition());
    }

    @Test
    void rejectsTheWrongBookAndKeepsTheInstalledKeywordIfExtractionFails() throws IOException {
        List<String> definition =
                List.of(
                        "New Keyword: Apocryphal: This is an optional rule.",
                        "On the Apocryphal Keyword");
        Path root = directory.resolve("official");
        var extractor = new PdfExtractor();
        Path wrongBook = createPdf("A Different Book", definition);
        assertThrows(
                IOException.class, () -> extractor.importBook(wrongBook, SOURCE_ID, root, null));
        assertFalse(Files.exists(root.resolve(SOURCE_ID)));

        extractor.importBook(createPdf(TITLE, definition), SOURCE_ID, root, null);
        Path keywordFile = root.resolve(SOURCE_ID).resolve(KEYWORDS_FILE);
        String installed = Files.readString(keywordFile);
        Path missingDefinition = createPdf(TITLE, List.of("On the Apocryphal Keyword"));
        IOException failure =
                assertThrows(
                        IOException.class,
                        () -> extractor.importBook(missingDefinition, SOURCE_ID, root, null));
        assertTrue(failure.getMessage().contains("page 5"));
        assertEquals(installed, Files.readString(keywordFile));
    }

    @Test
    void importsApocryphalFromTheLocalSupplementPdf() throws IOException {
        Path pdf = Path.of("data_source/miracles_of_the_solar_exalted.pdf");
        assumeTrue(Files.isRegularFile(pdf), "Local Miracles PDF is unavailable");
        new PdfExtractor().importBook(pdf, SOURCE_ID, directory.resolve("official"), null);

        String description = loadDefinition();
        assertTrue(description.contains("keyword is non-canonical"));
        assertTrue(description.endsWith("an actual Charm of the Solar Exalted."));
    }

    private String loadDefinition() {
        String previous = System.getProperty("vibethema.data.dir");
        System.setProperty("vibethema.data.dir", directory.toString());
        try {
            var keywords = new CharmDataService().loadKeywords();
            assertEquals(1, keywords.size());
            assertEquals("Apocryphal", keywords.getFirst().getName());
            return keywords.getFirst().getDescription();
        } finally {
            if (previous == null) System.clearProperty("vibethema.data.dir");
            else System.setProperty("vibethema.data.dir", previous);
        }
    }

    private Path createPdf(String title, List<String> keywordPage) throws IOException {
        Path pdf = Files.createTempFile(directory, "mse-", ".pdf");
        try (var document = new PDDocument()) {
            for (int i = 0; i < 6; i++) document.addPage(new PDPage());
            writeLines(document, 2, List.of(title));
            writeLines(document, 5, keywordPage);
            document.save(pdf.toFile());
        }
        return pdf;
    }

    private static void writeLines(PDDocument document, int pageIndex, List<String> lines)
            throws IOException {
        try (var stream = new PDPageContentStream(document, document.getPage(pageIndex))) {
            stream.beginText();
            stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            stream.setLeading(16);
            stream.newLineAtOffset(50, 700);
            for (String line : lines) {
                stream.showText(line);
                stream.newLine();
            }
            stream.endText();
        }
    }
}
