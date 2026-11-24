package com.vibethema.scratch;

import com.vibethema.service.PdfExtractor;
import com.vibethema.service.SourceManifest;
import java.nio.file.Path;

public class ExtractDebug {
    public static void main(String[] args) throws Exception {
        new PdfExtractor()
                .importBook(
                        Path.of("data_source/core_book.pdf"),
                        SourceManifest.CORE_SOURCE_ID,
                        Path.of("debug_output"),
                        progress -> {
                            System.out.println("Progress: " + (int) (progress * 100) + "%");
                        });
        System.out.println("Extraction complete. Files saved to debug_output.");
    }
}
