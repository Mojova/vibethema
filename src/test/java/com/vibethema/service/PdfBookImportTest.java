package com.vibethema.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vibethema.service.pdf.BookPdfImporter;
import com.vibethema.service.pdf.PdfBookRegistry;
import com.vibethema.service.pdf.core.CoreBookImporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfBookImportTest {
    @TempDir Path directory;

    @Test
    void registeredBookUsesItsOwnLayoutAndReadsDependenciesFromTheTargetCatalog()
            throws IOException {
        var base = new TestBook("base", List.of());
        var supplement = new TestBook("supplement", List.of(base.sourceId()));
        var registry = new PdfBookRegistry(List.of(new CoreBookImporter(), base, supplement));
        var extractor = new PdfExtractor(registry);
        Path root = directory.resolve("official");
        Path pdf = createPdf(supplement.sourceId(), "first import");
        Path installed = root.resolve(supplement.sourceId());

        IOException missing =
                assertThrows(
                        IOException.class,
                        () -> extractor.importBook(pdf, supplement.sourceId(), root, null));
        assertTrue(missing.getMessage().contains("Import base before supplement"));
        assertFalse(Files.exists(installed));

        extractor.importBook(
                createPdf(base.sourceId(), "dependency data"), base.sourceId(), root, null);
        List<Double> progress = new ArrayList<>();
        extractor.importBook(pdf, supplement.sourceId(), root, progress::add);
        assertEquals(List.of(0.5, 1.0), progress);
        assertTrue(extractor.isInstalled(supplement.sourceId(), root));
        assertFalse(extractor.isInstalled(SourceManifest.CORE_SOURCE_ID, root));
        assertEquals(supplement.sourceId(), SourceManifest.readFrom(installed).sourceId);
        assertEquals(
                "first import + dependency data", Files.readString(installed.resolve("data.txt")));
        assertEquals("dependency data", Files.readString(root.resolve("base/data.txt")));
    }

    @Test
    void wrongBookAndInvalidOutputLeaveAnInstalledCatalogInPlace() throws IOException {
        var book = new TestBook("supplement", List.of());
        var extractor = new PdfExtractor(new PdfBookRegistry(List.of(book)));
        Path root = directory.resolve("official");
        Path installed = root.resolve(book.sourceId());
        extractor.importBook(createPdf(book.sourceId(), "original"), book.sourceId(), root, null);

        Path wrongBook = createPdf("different-book", "wrong source");
        Path incomplete = createPdf(book.sourceId(), null);
        assertThrows(
                IOException.class,
                () -> extractor.importBook(wrongBook, book.sourceId(), root, null));
        assertThrows(
                IOException.class,
                () -> extractor.importBook(incomplete, book.sourceId(), root, null));
        assertEquals("original", Files.readString(installed.resolve("data.txt")));
        assertThrows(
                IOException.class,
                () -> extractor.importBook(wrongBook, "unregistered", root, null));
        assertFalse(Files.exists(root.resolve("unregistered")));
    }

    private Path createPdf(String sourceId, String data) throws IOException {
        Path path = Files.createTempFile(directory, sourceId, ".pdf");
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            document.getDocumentInformation().setTitle(sourceId);
            document.getDocumentInformation().setSubject(data);
            document.save(path.toFile());
        }
        return path;
    }

    private record TestBook(String sourceId, List<String> requiredSources)
            implements BookPdfImporter {
        @Override
        public String displayName() {
            return sourceId;
        }

        @Override
        public SourceManifest createManifest() {
            return new SourceManifest(sourceId, displayName(), "3e", "test");
        }

        @Override
        public void validatePdf(PDDocument document) throws IOException {
            if (!sourceId.equals(document.getDocumentInformation().getTitle())) {
                throw new IOException("Unexpected book");
            }
        }

        @Override
        public void extract(
                PDDocument document,
                Path output,
                Map<String, Path> dependencies,
                DoubleConsumer progress)
                throws IOException {
            String data = document.getDocumentInformation().getSubject();
            if (data != null) {
                for (Path dependency : dependencies.values()) {
                    data += " + " + Files.readString(dependency.resolve("data.txt"));
                }
                Files.writeString(output.resolve("data.txt"), data);
            }
            progress.accept(0.5);
        }

        @Override
        public void validateCatalog(Path sourceDirectory) throws IOException {
            if (!Files.isRegularFile(sourceDirectory.resolve("data.txt"))) {
                throw new IOException("Missing catalog data");
            }
        }
    }
}
