package com.vibethema.service.pdf.core;

import static com.vibethema.service.pdf.core.CoreCharmExtractor.ABILITIES;
import static com.vibethema.service.pdf.core.CorePdfDescription.isSidebarLine;

import java.util.List;
import java.util.Locale;
import java.util.Set;

record CoreCharmMetadata(
        String type, String keywords, String duration, String prerequisites, int descriptionStart) {
    private enum Field {
        NONE,
        TYPE,
        KEYWORDS,
        DURATION,
        PREREQUISITES
    }

    private static final List<String> DESCRIPTION_STARTS =
            List.of(
                    "The ",
                    "This ",
                    "If ",
                    "When ",
                    "A ",
                    "An ",
                    "Solar ",
                    "Lawgiver ",
                    "Exalt ",
                    "Once ",
                    "After ",
                    "At ",
                    "By ",
                    "With ",
                    "Cast ",
                    "Solars ",
                    "Drawing ",
                    "Charging ",
                    "Seething ",
                    "Palming ",
                    "Honing ",
                    "Clearing ",
                    "While ",
                    "To ",
                    "Holding ",
                    "Sensing ",
                    "Through ",
                    "Even ",
                    "Like ",
                    "Accepting ",
                    "Given ",
                    "Tuning ",
                    "Homing ",
                    "Channeling ",
                    "During ",
                    "Throughout ",
                    "Under ",
                    "Across ",
                    "Within ",
                    "Upon ",
                    "Because ",
                    "Since ",
                    "Characters ",
                    "Sometimes ",
                    "Striking ",
                    "Summoning ",
                    "Fearless ",
                    "Racing ",
                    "Attuned ",
                    "Striving ",
                    "Meditating ",
                    "It is ",
                    "Using ",
                    "Focusing ",
                    "Relentless ",
                    "Once per ",
                    "In ",
                    "Lightening ",
                    "Locked ",
                    "Hardening ",
                    "Empowered ",
                    "As ",
                    "Tearing ",
                    "Hers ",
                    "Feeling ",
                    "Driven ",
                    "Ripping ",
                    "Tossing ",
                    "Assuming ",
                    "Lifting ",
                    "Pulling ",
                    "That’s ",
                    "Note: ");

    static CoreCharmMetadata parse(
            String[] lines, int descStartIdx, CoreCharmPrerequisiteParser prerequisites) {
        String type = "";
        String keywords = "";
        String duration = "";
        String rawPrereqs = "";
        Field field = Field.NONE;
        boolean skippingMetadataSidebar = false;

        for (int i = descStartIdx; i < Math.min(lines.length, descStartIdx + 10); i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;

            if (isMetadataSidebarHeader(line)) {
                skippingMetadataSidebar = true;
                descStartIdx = i + 1;
                continue;
            }
            if (skippingMetadataSidebar) {
                if (line.startsWith("Duration:") || line.startsWith("Prerequisite Charms:")) {
                    skippingMetadataSidebar = false;
                } else {
                    descStartIdx = i + 1;
                    continue;
                }
            }

            // Skip known sidebar/page junk lines in the metadata block
            if (isSidebarLine(line)) {
                descStartIdx = i + 1;
                continue;
            }

            if (line.startsWith("Type:")) {
                type = line.replace("Type:", "").trim();
                if (type.contains("Keywords:")) {
                    String[] bits = type.split("Keywords:");
                    type = bits[0].trim();
                    keywords = bits[1].trim();
                    field = Field.KEYWORDS;
                } else {
                    field = Field.TYPE;
                }
                descStartIdx = i + 1;
            } else if (line.startsWith("Keywords:")) {
                keywords = line.replace("Keywords:", "").trim();
                if (keywords.contains("Duration:")) {
                    String[] bits = keywords.split("Duration:");
                    keywords = bits[0].trim();
                    duration = bits[1].trim();
                    field = Field.DURATION;
                } else {
                    field = Field.KEYWORDS;
                }
                descStartIdx = i + 1;
            } else if (line.startsWith("Duration:")) {
                duration = line.replace("Duration:", "").trim();
                if (duration.contains("Prerequisite Charms:")) {
                    String[] bits = duration.split("Prerequisite Charms:");
                    duration = bits[0].trim();
                    rawPrereqs = bits[1].trim();
                    field = Field.PREREQUISITES;
                } else {
                    field = Field.DURATION;
                }
                descStartIdx = i + 1;
            } else if (line.startsWith("Prerequisite Charms:")) {
                rawPrereqs = line.replace("Prerequisite Charms:", "").trim();
                field = Field.PREREQUISITES;
                descStartIdx = i + 1;
            } else if (field != Field.NONE && !line.contains(":") && !line.contains("Cost:")) {
                if (isLikelyDescription(line, field, keywords, rawPrereqs, prerequisites)) break;

                switch (field) {
                    case TYPE -> type += " " + line;
                    case KEYWORDS -> keywords += ", " + line;
                    case DURATION -> duration += " " + line;
                    case PREREQUISITES -> rawPrereqs += " " + line;
                    case NONE -> throw new IllegalStateException("Missing metadata field");
                }
                descStartIdx = i + 1;
            } else {
                break;
            }
        }

        return new CoreCharmMetadata(
                CoreCharmDescription.cleanField(type),
                CoreCharmDescription.cleanField(keywords),
                CoreCharmDescription.cleanField(duration),
                rawPrereqs,
                descStartIdx);
    }

    private static boolean isLikelyDescription(
            String line,
            Field field,
            String keywords,
            String rawPrereqs,
            CoreCharmPrerequisiteParser prerequisites) {
        if (field == Field.KEYWORDS && keywords.equalsIgnoreCase("none")) return true;
        if (field == Field.PREREQUISITES && rawPrereqs.equalsIgnoreCase("none")) return true;

        String trimmed = line.trim();
        if (trimmed.isEmpty()) return false;

        // Count-based alternatives often wrap the Ability list onto the following line.
        if (field == Field.PREREQUISITES
                && rawPrereqs.trim().matches("(?is).*\\bor\\s+any\\s+\\d+$")) {
            return false;
        }

        if (field == Field.PREREQUISITES && prerequisites.isKnownContinuation(trimmed, rawPrereqs))
            return false;

        // ALL CAPS lines are usually headers or sidebars
        if (trimmed.equals(trimmed.toUpperCase(Locale.ROOT)) && trimmed.length() > 5) {
            // Ignore known page junk that isn't a real description or header
            if (isSidebarLine(trimmed)) return false;
            return true;
        }

        // If we have prerequisites (the last likely field),
        // the next non-metadata line is likely the description.
        if (field == Field.PREREQUISITES && !rawPrereqs.isEmpty()) {
            // A description line almost always starts with a capital and isn't another field.
            // We differentiate from broken prerequisite fragments by length or ending punctuation.
            if (Character.isUpperCase(trimmed.charAt(0))
                    && !trimmed.contains(":")
                    && !trimmed.startsWith("Cost:")) {
                if (trimmed.length() > 25 || trimmed.endsWith(".")) return true;
            }
            return false;
        }

        // Sidebar headers often start with "ON " (e.g., "ON SURPRISE ANTICIPATION METHOD")
        if (trimmed.startsWith("ON ") && trimmed.length() < 100) return true;

        // Ability headers
        if (ABILITIES.contains(trimmed)) return true;

        return DESCRIPTION_STARTS.stream().anyMatch(trimmed::startsWith);
    }

    private static boolean isMetadataSidebarHeader(String line) {
        return Set.of(
                        "SCENE OF DESTRUCTION",
                        "MIXING STYLES",
                        "…WHAT?",
                        "ON TWISTED WORDS TECHNIQUE")
                .contains(line.toUpperCase(Locale.ROOT));
    }
}
