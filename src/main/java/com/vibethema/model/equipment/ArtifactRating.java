package com.vibethema.model.equipment;

import java.util.regex.Pattern;

final class ArtifactRating {
    private static final Pattern LEGACY_CORE_HEADING =
            Pattern.compile("^[^\\r\\n]+, Artifact ([2-5])(?=\\R|$)");

    private ArtifactRating() {}

    static Integer fromData(Integer rating, String source, String description) {
        if (rating != null || !"exalted-3e-core".equals(source) || description == null) {
            return rating;
        }
        // Older Core imports stored the rating only in the item's description heading.
        var heading = LEGACY_CORE_HEADING.matcher(description);
        return heading.find() ? Integer.valueOf(heading.group(1)) : null;
    }
}
