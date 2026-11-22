package com.vibethema.service;

import java.io.IOException;

/**
 * Service to check the status of system-wide data (charms, equipment) and whether required PDF
 * imports are complete.
 */
public class SystemDataService {

    /**
     * Only current-format Core imports enable character creation. Older imports must be repeated.
     */
    public boolean isCoreDataImported() {
        var source =
                new SourceCatalog()
                        .findSource("exalted-3e-core")
                        .filter(manifest ->
                                manifest.schemaVersion == SourceManifest.CURRENT_SCHEMA_VERSION);
        if (source.isEmpty()) return false;
        try {
            CoreCatalogLayout.requireComplete(
                    PathService.getOfficialSourcePath(source.get().sourceId));
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
