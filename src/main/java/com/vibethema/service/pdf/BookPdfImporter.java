package com.vibethema.service.pdf;

import com.vibethema.service.SourceManifest;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import org.apache.pdfbox.pdmodel.PDDocument;

/** PDF layout and catalog requirements for one published book. */
public interface BookPdfImporter {
    String sourceId();

    String displayName();

    SourceManifest createManifest();

    default List<String> requiredSources() {
        return List.of();
    }

    void validatePdf(PDDocument document) throws IOException;

    /** Writes into staging. Dependency paths point to installed catalogs for reading. */
    void extract(
            PDDocument document,
            Path output,
            Map<String, Path> dependencies,
            DoubleConsumer progress)
            throws IOException;

    /** Checks the catalog files produced by this book. The installer writes the manifest. */
    void validateCatalog(Path sourceDirectory) throws IOException;
}
