package com.vibethema.service;

/**
 * Service to check the status of system-wide data (charms, equipment) and whether required PDF
 * imports are complete.
 */
public class SystemDataService {

    /**
     * Only current-format Core imports enable character creation. Older imports must be repeated.
     */
    public boolean isCoreDataImported() {
        return new PdfExtractor()
                .isInstalled(SourceManifest.CORE_SOURCE_ID, PathService.getOfficialSourcesPath());
    }
}
