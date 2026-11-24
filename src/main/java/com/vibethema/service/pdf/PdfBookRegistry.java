package com.vibethema.service.pdf;

import com.vibethema.service.pdf.arms.ArmsBookImporter;
import com.vibethema.service.pdf.core.CoreBookImporter;
import com.vibethema.service.pdf.mse.MseBookImporter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Supported PDF importers in the order offered by the app. */
public final class PdfBookRegistry {
    private static final PdfBookRegistry STANDARD =
            new PdfBookRegistry(
                    List.of(new CoreBookImporter(), new MseBookImporter(), new ArmsBookImporter()));

    private final Map<String, BookPdfImporter> importers = new LinkedHashMap<>();

    public PdfBookRegistry(List<BookPdfImporter> importers) {
        for (BookPdfImporter importer : importers) {
            String id = importer.sourceId();
            if (!id.matches("[a-zA-Z0-9][a-zA-Z0-9._-]*")) {
                throw new IllegalArgumentException("Invalid PDF source ID: " + id);
            }
            if (this.importers.putIfAbsent(id, importer) != null) {
                throw new IllegalArgumentException("Duplicate PDF source ID: " + id);
            }
        }
    }

    public static PdfBookRegistry standard() {
        return STANDARD;
    }

    public List<BookPdfImporter> importers() {
        return List.copyOf(importers.values());
    }

    public Optional<BookPdfImporter> find(String sourceId) {
        return Optional.ofNullable(importers.get(sourceId));
    }
}
