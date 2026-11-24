package com.vibethema.service;

import com.google.gson.JsonParseException;
import com.vibethema.service.pdf.BookPdfImporter;
import com.vibethema.service.pdf.PdfBookRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleConsumer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;

/** Coordinates imports of registered books into an official source catalog. */
public final class PdfExtractor {
    private final PdfBookRegistry registry;

    public PdfExtractor() {
        this(PdfBookRegistry.standard());
    }

    public PdfExtractor(PdfBookRegistry registry) {
        this.registry = registry;
    }

    public void importBook(
            Path pdfFile, String sourceId, Path sourcesRoot, DoubleConsumer progressCallback)
            throws IOException {
        BookPdfImporter importer = requireImporter(sourceId);
        Path root = sourcesRoot.toAbsolutePath().normalize();
        Map<String, Path> dependencies = findDependencies(importer, root);

        SourceManifest manifest = importer.createManifest();
        if (!sourceId.equals(manifest.sourceId)) {
            throw new IOException("PDF importer returned the wrong manifest for " + sourceId);
        }
        ImportContext context = new ImportContext(manifest, root.resolve(sourceId));
        DoubleConsumer progress = progressCallback == null ? ignored -> {} : progressCallback;
        SourceInstaller.install(
                context,
                staging -> {
                    try (PDDocument document = Loader.loadPDF(pdfFile.toFile())) {
                        importer.validatePdf(document);
                        importer.extract(document, staging, dependencies, progress);
                    }
                    importer.validateCatalog(staging);
                });
        progress.accept(1.0);
    }

    public boolean isInstalled(String sourceId, Path sourcesRoot) {
        try {
            requireInstalled(requireImporter(sourceId), sourcesRoot);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private BookPdfImporter requireImporter(String sourceId) throws IOException {
        return registry.find(sourceId)
                .orElseThrow(() -> new IOException("Unsupported PDF source ID: " + sourceId));
    }

    private Map<String, Path> findDependencies(BookPdfImporter importer, Path root)
            throws IOException {
        Map<String, Path> dependencies = new LinkedHashMap<>();
        for (String requiredId : importer.requiredSources()) {
            BookPdfImporter required = requireImporter(requiredId);
            try {
                dependencies.put(requiredId, requireInstalled(required, root));
            } catch (IOException e) {
                throw new IOException(
                        "Import "
                                + required.displayName()
                                + " before "
                                + importer.displayName()
                                + ". "
                                + e.getMessage(),
                        e);
            }
        }
        return Collections.unmodifiableMap(dependencies);
    }

    private static Path requireInstalled(BookPdfImporter importer, Path root) throws IOException {
        Path directory = root.resolve(importer.sourceId());
        SourceManifest manifest;
        try {
            manifest = SourceManifest.readFrom(directory);
        } catch (IOException | JsonParseException e) {
            throw new IOException("Cannot read the installed source manifest in " + directory, e);
        }
        if (manifest == null
                || !importer.sourceId().equals(manifest.sourceId)
                || manifest.schemaVersion != SourceManifest.CURRENT_SCHEMA_VERSION) {
            throw new IOException("Invalid or outdated source manifest in " + directory);
        }
        importer.validateCatalog(directory);
        return directory;
    }
}
