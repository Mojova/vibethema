package com.vibethema.service.pdf.core;

import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.CharmKind;
import com.vibethema.service.DefinitionId;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Imports the Core Book's Solar and Martial Arts Charms. */
public final class CoreCharmExtractor {
    static final List<String> ABILITIES =
            List.of(
                    "Archery",
                    "Athletics",
                    "Awareness",
                    "Brawl",
                    "Bureaucracy",
                    "Craft",
                    "Dodge",
                    "Integrity",
                    "Investigation",
                    "Larceny",
                    "Linguistics",
                    "Lore",
                    "Martial Arts",
                    "Medicine",
                    "Melee",
                    "Occult",
                    "Performance",
                    "Presence",
                    "Resistance",
                    "Ride",
                    "Sail",
                    "Socialize",
                    "Stealth",
                    "Survival",
                    "Thrown",
                    "War");

    private static final Pattern CHARM_START = Pattern.compile("\n(?=[^\n]+\nCost:)");
    private static final Pattern STYLE_HEADING =
            Pattern.compile(
                    "(?m)^(Snake|Tiger|Single Point Shining Into the Void|White Reaper|Ebon"
                            + " Shadow|Crane|Silver-Voiced Nightingale|Righteous Devil|Black"
                            + " Claw|Dreaming Pearl Courtesan|Steel Devil)\\s+Style[ \t]*$");
    private static final Pattern MINIMUMS =
            Pattern.compile("Mins: (.*?), Essence (\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ABILITY_MINIMUM = Pattern.compile("(.+?)\\s+(\\d+)");
    private static final Pattern COST = Pattern.compile("Cost: (.*?);");
    private static final Pattern METADATA_LINE =
            Pattern.compile(
                    "(?m)^(?:Cost|Mins|Type|Keywords|Duration|Prerequisite"
                            + " Charms):[^\\r\\n]*\\x{00a0}[^\\r\\n]*");

    private final String sourceId;
    private final Path output;

    private record Section(String text, String style) {}

    private record Header(String name, String costLine, int nextLine) {}

    private record Minimums(
            String ability,
            int abilityDots,
            Map<String, Integer> additionalAbilityMinimums,
            int essence,
            int nextLine) {}

    public CoreCharmExtractor(String sourceId, Path output) {
        this.sourceId = Objects.requireNonNull(sourceId);
        this.output = Objects.requireNonNull(output);
    }

    /** Writes Charm collections and returns Solar Charm IDs by name for Evocation resolution. */
    public Map<String, String> extractAndSave(String text) throws IOException {
        List<ParsedCharm> charms = parseCharms(text);
        CoreCharmDescription.repairInterleavedDescriptions(charms);
        var prerequisites = new CoreCharmPrerequisiteResolver(sourceId, charms).resolve();
        new CoreCharmWriter(sourceId, output).write(charms, prerequisites);

        Map<String, String> solarCharmIds = new LinkedHashMap<>();
        for (ParsedCharm charm : charms) {
            if (ABILITIES.contains(charm.ability())) {
                solarCharmIds.put(charm.name(), charm.id());
            }
        }
        return solarCharmIds;
    }

    private List<ParsedCharm> parseCharms(String text) {
        String[] parts = CHARM_START.split(cleanSection(text));
        var prerequisites = new CoreCharmPrerequisiteParser(knownCharmNames(parts), sourceId);
        Map<String, List<ParsedCharm>> solar = new HashMap<>();
        ABILITIES.forEach(ability -> solar.put(ability, new ArrayList<>()));
        Map<String, List<ParsedCharm>> martialArts = new HashMap<>();
        for (Section section : findSections(parts)) {
            ParsedCharm charm = parseCharm(section, prerequisites);
            if (charm == null) continue;
            if (solar.containsKey(charm.ability())) {
                solar.get(charm.ability()).add(charm);
            } else {
                martialArts.computeIfAbsent(charm.ability(), key -> new ArrayList<>()).add(charm);
            }
        }

        List<ParsedCharm> charms = new ArrayList<>();
        solar.values().forEach(charms::addAll);
        martialArts.values().forEach(charms::addAll);
        return charms;
    }

    private static String cleanSection(String text) {
        // Certain Core metadata blocks use nonbreaking spaces, including around both
        // labels in a combined Cost/Mins line. Normalize these before splitting Charms.
        text =
                METADATA_LINE
                        .matcher(text)
                        .replaceAll(match ->
                                Matcher.quoteReplacement(match.group().replace('\u00a0', ' ')));
        // Pre-process: Strip Core Book page-junk blocks before splitting
        // Patterns: "[Header/Chapter]\nEX3\n[Page#]" or similar
        return text.replaceAll(
                        "(?m)^(?:[A-Z\\s]{5,}|SOLAR CHARMS|MARTIAL ARTS CHARMS)\\s*\\n"
                                + "E\\s*X\\s*3\\s*\\n"
                                + "\\d{3}\\s*\\n",
                        "\n")
                .replaceAll("(?m)^\\n\\d{3}\\s*\\nE\\s*X\\s*3\\s*\\n(?:[A-Z\\s]{5,})", "\n")
                // PDF extraction can wrap a charm title at the line end immediately
                // before its Cost line (for example, "Disci-\\npline\\nCost:").
                .replaceAll(
                        "(?m)^([A-Z][^\\n]*?)[-\\u00AD\\u2010-\\u2014]\\n([a-z][^\\n]*)\\n(?=Cost:)",
                        "$1$2\n");
    }

    private static Set<String> knownCharmNames(String[] parts) {
        Set<String> names = new HashSet<>();
        for (String part : parts) {
            Header header = findHeader(part.trim().split("\n"));
            if (header != null) names.add(header.name());
        }
        return names;
    }

    private static List<Section> findSections(String[] parts) {
        List<Section> sections = new ArrayList<>();
        String style = null;
        for (String part : parts) {
            String charmStyle = style;
            Matcher headings = STYLE_HEADING.matcher(part);
            int firstHeading = part.length();
            while (headings.find()) {
                firstHeading = Math.min(firstHeading, headings.start());
                style = headings.group(1).replaceAll("\\s+", " ") + " Style";
            }
            // A heading at the end introduces the following Charm's style.
            sections.add(new Section(part.substring(0, firstHeading).trim(), charmStyle));
        }
        return sections;
    }

    private ParsedCharm parseCharm(Section section, CoreCharmPrerequisiteParser prerequisites) {
        String[] lines = section.text().split("\n");
        if (lines.length < 3) return null;
        Header header = findHeader(lines);
        if (header == null) return null;

        Minimums minimums = parseMinimums(header, lines, section.style());
        if (minimums == null) return null;
        CoreCharmMetadata metadata =
                CoreCharmMetadata.parse(lines, minimums.nextLine(), prerequisites);
        String description = parseDescription(lines, metadata.descriptionStart());

        return new ParsedCharm(
                charmId(sourceId, header.name(), minimums.ability()),
                header.name(),
                minimums.ability(),
                minimums.abilityDots(),
                minimums.additionalAbilityMinimums(),
                minimums.essence(),
                parseCost(header.costLine()),
                metadata.type(),
                parseKeywords(metadata.keywords(), description),
                metadata.duration(),
                description,
                section.text(),
                prerequisites.parse(metadata.prerequisites(), minimums.ability()));
    }

    private static Header findHeader(String[] lines) {
        for (int index = 0; index < lines.length - 1; index++) {
            String costLine = lines[index + 1].trim();
            if (costLine.startsWith("Cost:")) {
                return new Header(lines[index].trim(), costLine, index + 2);
            }
        }
        return null;
    }

    private static Minimums parseMinimums(Header header, String[] lines, String style) {
        String text = header.costLine();
        int nextLine = header.nextLine();
        if (!text.contains("Essence") && nextLine < lines.length) {
            text += " " + lines[nextLine++].trim();
        }
        text = text.replaceAll("[-\\u00AD\\u2010-\\u2014]\\s*(?=[a-z])", "");
        Matcher matcher = MINIMUMS.matcher(text);
        if (!matcher.find()) return null;

        var abilityMinimums = new LinkedHashMap<String, Integer>();
        for (String minimum : matcher.group(1).split(",", -1)) {
            Matcher abilityMinimum = ABILITY_MINIMUM.matcher(minimum.trim());
            if (!abilityMinimum.matches() || !ABILITIES.contains(abilityMinimum.group(1)))
                return null;
            abilityMinimums.put(
                    abilityMinimum.group(1), Integer.parseInt(abilityMinimum.group(2)));
        }

        var primary = abilityMinimums.pollFirstEntry();
        String ability = primary.getKey();
        if (style != null && ability.equals("Martial Arts")) ability = style;
        return new Minimums(
                ability,
                primary.getValue(),
                abilityMinimums,
                Integer.parseInt(matcher.group(2)),
                nextLine);
    }

    private static String parseCost(String costLine) {
        Matcher matcher = COST.matcher(costLine);
        return matcher.find() ? matcher.group(1) : costLine.replace("Cost: ", "").split(";")[0];
    }

    private static String parseDescription(String[] lines, int start) {
        StringBuilder description = new StringBuilder();
        for (int index = start; index < lines.length; index++) {
            // Sidebars may interrupt a description. Only the next Ability ends it here.
            if (ABILITIES.contains(lines[index].trim())) break;
            description.append(lines[index]).append("\n");
        }
        return CoreCharmDescription.cleanDescription(description.toString());
    }

    private static List<String> parseKeywords(String keywords, String description) {
        List<String> result = new ArrayList<>();
        if (!keywords.isEmpty() && !keywords.equalsIgnoreCase("None")) {
            for (String keyword : keywords.split(",")) {
                String name = keyword.trim();
                if (!name.isEmpty()) result.add(name);
            }
        }
        if (description.toLowerCase(Locale.ROOT).contains("repurchase")
                && !result.contains("Stackable")) {
            result.add("Stackable");
        }
        return result;
    }

    static String charmId(String sourceId, String name, String ability) {
        boolean solar = ABILITIES.contains(ability);
        return DefinitionId.forCharm(
                sourceId,
                solar ? CharmKind.EXALTED : CharmKind.MARTIAL_ARTS,
                solar ? ExaltType.SOLAR : null,
                name,
                ability);
    }
}
