package com.vibethema.service.pdf.core;

import com.vibethema.service.pdf.base.BaseCharmExtractor;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CoreCharmExtractor extends BaseCharmExtractor {
    @Override
    protected com.vibethema.model.mystic.CharmKind kindForAbility(String ability) {
        return ABILITIES.contains(ability)
                ? com.vibethema.model.mystic.CharmKind.EXALTED
                : com.vibethema.model.mystic.CharmKind.MARTIAL_ARTS;
    }

    public CoreCharmExtractor() {
        exaltType = com.vibethema.model.ExaltType.SOLAR;
    }

    @Override
    public void extractAndSave(String text, String suffix) throws IOException {
        // Pre-process: Strip Core Book page-junk blocks before splitting
        // Patterns: "[Header/Chapter]\nEX3\n[Page#]" or similar
        text =
                text.replaceAll(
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

        Map<String, List<Map<String, Object>>> charmsByAbility = new HashMap<>();
        Map<String, List<Map<String, Object>>> charmsByMartialArtsStyle = new HashMap<>();
        for (String abil : ABILITIES) {
            charmsByAbility.put(abil, new ArrayList<>());
        }

        String currentMartialArtsStyle = null;

        // Split by Name + Cost line
        String[] parts = text.split("\n(?=[^\n]+\nCost:)");
        Set<String> knownCharmNames = new HashSet<>();
        for (String candidatePart : parts) {
            String[] candidateLines = candidatePart.trim().split("\n");
            for (int i = 0; i < candidateLines.length - 1; i++) {
                if (candidateLines[i + 1].trim().startsWith("Cost:")) {
                    knownCharmNames.add(candidateLines[i].trim());
                    break;
                }
            }
        }

        // Match only source section titles, including hyphenated and wrapped names.
        Pattern stylePattern =
                Pattern.compile(
                        "(?m)^(Snake|Tiger|Single Point Shining Into the Void|White Reaper|Ebon"
                                + " Shadow|Crane|Silver-Voiced Nightingale|Righteous Devil|Black"
                                + " Claw|Dreaming Pearl Courtesan|Steel Devil)\\s+Style[ \\t]*$");
        for (String originalPart : parts) {
            String part = originalPart;
            String charmStyle = currentMartialArtsStyle;
            Matcher styleMatcher = stylePattern.matcher(part);
            int firstStyleHeader = -1;
            while (styleMatcher.find()) {
                if (firstStyleHeader < 0) firstStyleHeader = styleMatcher.start();
                currentMartialArtsStyle = styleMatcher.group(1).replaceAll("\\s+", " ") + " Style";
            }
            // A title after this Charm belongs to the next section, not this definition.
            if (firstStyleHeader >= 0) part = part.substring(0, firstStyleHeader);
            String[] lines = part.trim().split("\\n");
            if (lines.length < 3) continue;

            String name = "";
            String costLine = "";
            int descStartIdx = 0;

            for (int i = 0; i < lines.length - 1; i++) {
                if (lines[i + 1].trim().startsWith("Cost:")) {
                    name = lines[i].trim();
                    costLine = lines[i + 1].trim();
                    descStartIdx = i + 2;
                    break;
                }
            }

            // Mins: [Ability] [Dots], Essence [Dots] - handle possible newlines by joining with
            // next line if needed
            String fullMinsLine = costLine;
            if (!costLine.contains("Essence") && descStartIdx < lines.length) {
                fullMinsLine += " " + lines[descStartIdx].trim();
                descStartIdx++;
            }
            fullMinsLine = fullMinsLine.replaceAll("[-\\u00AD\\u2010-\\u2014]\\s*(?=[a-z])", "");

            Pattern minsPattern =
                    Pattern.compile("Mins: (.*?) (\\d+), Essence (\\d+)", Pattern.CASE_INSENSITIVE);
            Matcher minsMatcher = minsPattern.matcher(fullMinsLine);
            if (!minsMatcher.find()) continue;

            String ability = minsMatcher.group(1).trim();
            int minAbilityValue = Integer.parseInt(minsMatcher.group(2));
            int minEssenceValue = Integer.parseInt(minsMatcher.group(3));

            if (!ABILITIES.contains(ability)) continue;
            if (ability.equalsIgnoreCase("Martial Arts") && charmStyle != null) {
                ability = charmStyle;
            }

            String type = "";
            String keywords = "";
            String duration = "";
            String rawPrereqs = "";
            String currentField = "";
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
                        currentField = "Keywords";
                    } else {
                        currentField = "Type";
                    }
                    descStartIdx = i + 1;
                } else if (line.startsWith("Keywords:")) {
                    keywords = line.replace("Keywords:", "").trim();
                    if (keywords.contains("Duration:")) {
                        String[] bits = keywords.split("Duration:");
                        keywords = bits[0].trim();
                        duration = bits[1].trim();
                        currentField = "Duration";
                    } else {
                        currentField = "Keywords";
                    }
                    descStartIdx = i + 1;
                } else if (line.startsWith("Duration:")) {
                    duration = line.replace("Duration:", "").trim();
                    if (duration.contains("Prerequisite Charms:")) {
                        String[] bits = duration.split("Prerequisite Charms:");
                        duration = bits[0].trim();
                        rawPrereqs = bits[1].trim();
                        currentField = "Prereqs";
                    } else {
                        currentField = "Duration";
                    }
                    descStartIdx = i + 1;
                } else if (line.startsWith("Prerequisite Charms:")) {
                    rawPrereqs = line.replace("Prerequisite Charms:", "").trim();
                    currentField = "Prereqs";
                    descStartIdx = i + 1;
                } else if (!currentField.isEmpty()
                        && !line.contains(":")
                        && !line.contains("Cost:")) {
                    if (isLikelyDescription(
                            line, currentField, keywords, rawPrereqs, knownCharmNames)) break;

                    if (currentField.equals("Type")) type += " " + line;
                    else if (currentField.equals("Keywords")) keywords += ", " + line;
                    else if (currentField.equals("Duration")) duration += " " + line;
                    else if (currentField.equals("Prereqs")) rawPrereqs += " " + line;
                    descStartIdx = i + 1;
                } else {
                    break;
                }
            }

            List<Object> prereqGroups = new ArrayList<>();
            Map<String, Object> bridgePrerequisite = null;
            String cleanPrereqs = rawPrereqs.trim();
            if (cleanPrereqs.equals("???")) cleanPrereqs = "";
            if (cleanPrereqs.toLowerCase(Locale.ROOT).startsWith("none")) {
                cleanPrereqs = cleanPrereqs.substring(4).trim();
            }

            if (!cleanPrereqs.isEmpty()) {
                if (cleanPrereqs.startsWith(",")) cleanPrereqs = cleanPrereqs.substring(1).trim();

                // Join hyphenated words broken across lines
                // Heuristic: dash followed by lowercase means a single word was broken (e.g.
                // Intercept- ing)
                //            dash followed by uppercase means a compound word (e.g. River- Binding)
                // We use a comprehensive set of Unicode dash characters to catch all PDF artifacts.
                String dashPattern = "[\\u002D\\u00AD\\u2010\\u2011\\u2012\\u2013\\u2014]";
                cleanPrereqs =
                        cleanPrereqs
                                .replaceAll(dashPattern + "\\s*(?=[a-z])", "")
                                .replaceAll(dashPattern + "\\s+(?=[A-Z])", "-");
                if (cleanPrereqs.toLowerCase(Locale.ROOT).startsWith("or any ")) {
                    cleanPrereqs = "None " + cleanPrereqs;
                }
                String normalizedPrerequisiteText = cleanPrereqs;

                // Charm names can themselves contain commas, such as "One Weapon, Two Blows".
                // Prefer an exact extracted Charm name before treating commas as separators.
                if (isExactKnownCharmName(cleanPrereqs, knownCharmNames)) {
                    Map<String, Object> group = new LinkedHashMap<>();
                    group.put("names", List.of(cleanPrereqs));
                    group.put("minCount", 0);
                    prereqGroups.add(group);
                    cleanPrereqs = "";
                }

                Matcher anyCharmOrCasteFavoredMatcher =
                        Pattern.compile(
                                        "(?i)^Any\\s+(?:one|1)\\s+(.+?)\\s+Charms?\\s+or\\s+(.+?)\\s+as\\s+Caste\\s+or\\s+Favored$")
                                .matcher(cleanPrereqs);
                if (anyCharmOrCasteFavoredMatcher.find()) {
                    String charmAbility = anyCharmOrCasteFavoredMatcher.group(1).trim();
                    String casteFavoredAbility = anyCharmOrCasteFavoredMatcher.group(2).trim();
                    String canonicalAbility =
                            ABILITIES.stream()
                                    .filter(a -> a.equalsIgnoreCase(charmAbility))
                                    .findFirst()
                                    .orElse(null);
                    if (canonicalAbility != null
                            && canonicalAbility.equalsIgnoreCase(casteFavoredAbility)) {
                        bridgePrerequisite = new LinkedHashMap<>();
                        bridgePrerequisite.put("normal", "any 1 " + canonicalAbility + " Charms");
                        bridgePrerequisite.put(
                                "alternate", canonicalAbility + " as Caste or Favored");
                        cleanPrereqs = "";
                    }
                }

                // Some prerequisites allow either of two named Charms. Model those as an
                // alternative only when both sides exactly match extracted Charm names.
                Matcher charmAlternativeMatcher =
                        Pattern.compile("(?i)^(.+?)\\s+or\\s+(.+)$").matcher(cleanPrereqs);
                if (charmAlternativeMatcher.find()) {
                    String firstCharm = charmAlternativeMatcher.group(1).trim();
                    String secondCharm = charmAlternativeMatcher.group(2).trim();
                    if (isExactKnownCharmName(firstCharm, knownCharmNames)
                            && isExactKnownCharmName(secondCharm, knownCharmNames)) {
                        bridgePrerequisite = new LinkedHashMap<>();
                        bridgePrerequisite.put("normal", firstCharm);
                        bridgePrerequisite.put("alternate", secondCharm);
                        cleanPrereqs = "";
                    }
                }

                Matcher anySingleAbility =
                        Pattern.compile("(?i)^(?:ten|10) charms from any one ability$")
                                .matcher(cleanPrereqs);
                if (anySingleAbility.find()) {
                    Map<String, Object> group = new LinkedHashMap<>();
                    group.put("names", List.of("__ANY_SINGLE_ABILITY__:10"));
                    group.put("minCount", 10);
                    prereqGroups.add(group);
                    cleanPrereqs = "";
                }

                Matcher mandatoryCountMatcher =
                        Pattern.compile(
                                        "(?i)^(.+?)\\s*\\+\\s*Any\\s+(one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\s+(.+?)\\s+Charms?$")
                                .matcher(cleanPrereqs);
                Matcher essenceThresholdCountMatcher =
                        Pattern.compile(
                                        "(?i)^Any\\s+(one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\s+Essence\\s+(\\d+)\\+\\s+(.+?)\\s+Charms?$")
                                .matcher(cleanPrereqs);
                if (essenceThresholdCountMatcher.find()) {
                    Map<String, Object> countGroup = new LinkedHashMap<>();
                    countGroup.put(
                            "names",
                            List.of(
                                    "__ANY_ABILITY_ESSENCE__:"
                                            + essenceThresholdCountMatcher.group(2)
                                            + ":"
                                            + essenceThresholdCountMatcher.group(3).trim()));
                    countGroup.put("minCount", parseNumber(essenceThresholdCountMatcher.group(1)));
                    prereqGroups.add(countGroup);
                    cleanPrereqs = "";
                }

                if (mandatoryCountMatcher.find()) {
                    Map<String, Object> countRule =
                            countFromAbilitiesRule(
                                    parseNumber(mandatoryCountMatcher.group(2)),
                                    mandatoryCountMatcher.group(3));
                    if (countRule != null) {
                        Map<String, Object> mandatoryGroup = new LinkedHashMap<>();
                        mandatoryGroup.put("names", List.of(mandatoryCountMatcher.group(1).trim()));
                        mandatoryGroup.put("minCount", 0);
                        prereqGroups.add(mandatoryGroup);
                        Map<String, Object> countGroup = new LinkedHashMap<>();
                        countGroup.put("rule", countRule);
                        prereqGroups.add(countGroup);
                        cleanPrereqs = "";
                    }
                } else {
                    Matcher countMatcher =
                            Pattern.compile(
                                            "(?i)^Any\\s+(one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\s+(.+?)\\s+Charms?$")
                                    .matcher(cleanPrereqs);
                    if (countMatcher.find()) {
                        Map<String, Object> countRule =
                                countFromAbilitiesRule(
                                        parseNumber(countMatcher.group(1)), countMatcher.group(2));
                        if (countRule != null) {
                            Map<String, Object> group = new LinkedHashMap<>();
                            group.put("rule", countRule);
                            prereqGroups.add(group);
                            cleanPrereqs = "";
                        }
                    }
                    if (!cleanPrereqs.isEmpty()) {
                        Matcher anyAbilityMatcher =
                                Pattern.compile("(?i)^Any\\s+(.+?)\\s+Charms?$")
                                        .matcher(cleanPrereqs);
                        if (anyAbilityMatcher.find()) {
                            Map<String, Object> countRule =
                                    countFromAbilitiesRule(1, anyAbilityMatcher.group(1));
                            if (countRule != null) {
                                Map<String, Object> group = new LinkedHashMap<>();
                                group.put("rule", countRule);
                                prereqGroups.add(group);
                                cleanPrereqs = "";
                            }
                        }
                    }
                }

                // Bridge prerequisites are alternatives to the ordinary path. Preserve both
                // branches so the resolver does not turn the alternate Ability names into fake
                // Charm IDs.
                Matcher bridgeMatcher =
                        Pattern.compile("(?i)^(.+?)\\s+or\\s+any\\s+(\\d+)\\s+(.+)$")
                                .matcher(cleanPrereqs);
                if (bridgeMatcher.find()) {
                    Map<String, Object> bridge = new LinkedHashMap<>();
                    bridge.put("normal", bridgeMatcher.group(1).trim());
                    bridge.put(
                            "alternate",
                            "any " + bridgeMatcher.group(2) + " " + bridgeMatcher.group(3).trim());
                    // The normal branch is resolved from this marker after extraction. Clear
                    // groups so the generic fallback cannot add an AND branch.
                    rawPrereqs = "";
                    prereqGroups.clear();
                    bridgePrerequisite = bridge;
                }

                // Detect patterns like "Any two Keen (Sense) Techniques"
                Pattern anyKeenPattern =
                        Pattern.compile("(?i)Any (two|three|\\d+) Keen \\(Sense\\) Techniques");
                Matcher keenMatcher = anyKeenPattern.matcher(cleanPrereqs);

                // Detect patterns like "Awakening Eye + Any 3 non-Excellency Awareness Charms"
                // Note: PDF artifacts may result in "non-Ex- cellency"
                Pattern complexAnyPattern =
                        Pattern.compile(
                                "(?i)(.*?) \\+ Any (\\d+) (?:non-Ex-?\\s*cellency )?(?:[\\w\\s-]+?"
                                        + " )?Charms");
                Matcher complexMatcher = complexAnyPattern.matcher(cleanPrereqs);
                Matcher nonExcellencyAbilityMatcher =
                        Pattern.compile(
                                        "(?i)^(.+?)\\s*\\+\\s*Any\\s+(\\d+)\\s+non-Ex-?\\s*cellency\\s+(.+?)\\s+Charms$")
                                .matcher(cleanPrereqs);

                if (keenMatcher.find()) {
                    Map<String, Object> group = new LinkedHashMap<>();
                    group.put("label", keenMatcher.group(0));
                    group.put(
                            "names",
                            Arrays.asList(
                                    "Keen Sight Technique",
                                    "Keen Hearing and Touch Technique",
                                    "Keen Taste and Smell Technique"));
                    group.put("minCount", parseNumber(keenMatcher.group(1)));
                    prereqGroups.add(group);
                } else if (nonExcellencyAbilityMatcher.find()) {
                    String mandatoryName = nonExcellencyAbilityMatcher.group(1).trim();
                    Map<String, Object> mandatoryGroup = new LinkedHashMap<>();
                    mandatoryGroup.put("names", List.of(mandatoryName));
                    mandatoryGroup.put("minCount", 0);
                    prereqGroups.add(mandatoryGroup);

                    Map<String, Object> countRule = new LinkedHashMap<>();
                    countRule.put("type", "countFromAbilities");
                    countRule.put(
                            "abilities", List.of(nonExcellencyAbilityMatcher.group(3).trim()));
                    countRule.put("count", Integer.parseInt(nonExcellencyAbilityMatcher.group(2)));
                    countRule.put("excludedCharmIds", List.of(charmId(mandatoryName, ability)));
                    countRule.put("excludeExcellencies", true);
                    Map<String, Object> countGroup = new LinkedHashMap<>();
                    countGroup.put("rule", countRule);
                    prereqGroups.add(countGroup);
                } else if (complexMatcher.find()) {
                    String mandatoryName = complexMatcher.group(1).trim();
                    String countStr = complexMatcher.group(2);
                    String fullMatch = complexMatcher.group(0).toLowerCase(Locale.ROOT);
                    boolean nonExcellency =
                            fullMatch.contains("non-excellency")
                                    || fullMatch.contains("non-ex-cellency")
                                    || fullMatch.contains("non-ex- cellency");

                    // Mandatory part
                    Map<String, Object> mandatoryGroup = new LinkedHashMap<>();
                    mandatoryGroup.put("names", Arrays.asList(mandatoryName));
                    mandatoryGroup.put("minCount", 0);
                    prereqGroups.add(mandatoryGroup);

                    // Optional part with metadata for resolution
                    Map<String, Object> optionalGroup = new LinkedHashMap<>();
                    String flags = nonExcellency ? "|non-Excellency" : "";
                    optionalGroup.put(
                            "names",
                            Arrays.asList("__OTHERS_EXCEPT:" + mandatoryName + flags + "__"));
                    optionalGroup.put("minCount", Integer.parseInt(countStr));
                    prereqGroups.add(optionalGroup);
                } else {
                    // Split on commas except when adjacent comma-delimited pieces form one
                    // extracted Charm name, such as "One Weapon, Two Blows".
                    for (String p : splitPrerequisiteNames(cleanPrereqs, knownCharmNames)) {
                        String trimmed = p.replaceAll("\\s+", " ").trim();
                        if (trimmed.isEmpty()
                                || trimmed.startsWith("The ")
                                || trimmed.length() > 100) continue;

                        // The Core PDF misnames Crippling Pressure-Point Strike as
                        // "Crippling Pressure-Point Attack" in Essence Venom Strike's prereqs.
                        trimmed = canonicalKnownCharmName(trimmed, knownCharmNames);

                        Matcher countMatcher =
                                Pattern.compile("(.*?) \\(x(\\d+)\\)").matcher(trimmed);
                        Map<String, Object> group = new LinkedHashMap<>();
                        if (countMatcher.find()) {
                            group.put("names", Arrays.asList(countMatcher.group(1).trim()));
                            group.put("minCount", Integer.parseInt(countMatcher.group(2)));
                        } else {
                            // Produce a Map group for consistency
                            group.put("names", Arrays.asList(trimmed));
                            group.put("minCount", 0);
                        }
                        prereqGroups.add(group);
                    }
                }
            }

            type = cleanField(type);
            keywords = cleanField(keywords);
            duration = cleanField(duration);

            Pattern costPattern = Pattern.compile("Cost: (.*?);");
            Matcher costMatcher = costPattern.matcher(costLine);
            String cost =
                    costMatcher.find()
                            ? costMatcher.group(1)
                            : costLine.replace("Cost: ", "").split(";")[0];

            StringBuilder descRaw = new StringBuilder();
            for (int i = descStartIdx; i < lines.length; i++) {
                String line = lines[i].trim();
                // If it's a section header, we've gone past the description
                // But do NOT break on sidebars here, as they can occur mid-description
                if (ABILITIES.contains(line)) break;
                descRaw.append(lines[i]).append("\n");
            }

            String fullText = cleanDescription(descRaw.toString());
            String charmId = charmId(name, ability);

            Map<String, Object> charmMap = new LinkedHashMap<>();
            charmMap.put("id", charmId);
            charmMap.put("name", name);
            charmMap.put("ability", ability);
            charmMap.put("minAbility", minAbilityValue);
            charmMap.put("minEssence", minEssenceValue);
            charmMap.put("prerequisites", prereqGroups);
            if (!rawPrereqs.isBlank()) charmMap.put("prerequisiteText", rawPrereqs.trim());
            if (bridgePrerequisite != null) charmMap.put("bridgePrerequisite", bridgePrerequisite);
            charmMap.put("cost", cost);
            charmMap.put("type", type);
            List<String> kwList = new ArrayList<>();
            if (!keywords.isEmpty() && !keywords.equalsIgnoreCase("None")) {
                for (String kw : keywords.split(",")) {
                    String t = kw.trim();
                    if (!t.isEmpty()) kwList.add(t);
                }
            }
            // Automate Stackable if 'repurchase' is mentioned in the full text
            if (fullText.toLowerCase(Locale.ROOT).contains("repurchase")
                    && !kwList.contains("Stackable")) {
                kwList.add("Stackable");
            }
            charmMap.put("keywords", kwList);
            charmMap.put("duration", duration);
            charmMap.put("fullText", fullText);
            charmMap.put("rawData", part.trim());

            if (charmsByAbility.containsKey(ability)) {
                charmsByAbility.get(ability).add(charmMap);
            } else {
                charmsByMartialArtsStyle
                        .computeIfAbsent(ability, k -> new ArrayList<>())
                        .add(charmMap);
            }
        }

        List<Map<String, Object>> allCharms = new ArrayList<>();
        charmsByAbility.values().forEach(allCharms::addAll);
        charmsByMartialArtsStyle.values().forEach(allCharms::addAll);
        repairKnownDescriptionFlow(allCharms);
        resolvePrerequisites(allCharms);

        saveCharms(charmsByAbility, suffix, false);
        saveCharms(charmsByMartialArtsStyle, suffix, true);
    }

    private String cleanField(String val) {
        if (val == null) return "";
        // Use a more aggressive regex to catch header/footer junk in fields
        String cleaned =
                val.replaceAll("(?i)\\s*C\\s*H\\s*A\\s*R\\s*M\\s*S\\s*", " ")
                        .replaceAll("(?i)\\s*E\\s*X\\s*3\\s*", " ")
                        .replaceAll("\\s*\\d{3}\\s*", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
        return cleaned;
    }

    private boolean isLikelyDescription(
            String line,
            String currentField,
            String keywords,
            String rawPrereqs,
            Set<String> knownCharmNames) {
        if (currentField.equals("Keywords") && keywords.equalsIgnoreCase("none")) return true;
        if (currentField.equals("Prereqs") && rawPrereqs.equalsIgnoreCase("none")) return true;

        String trimmed = line.trim();
        if (trimmed.isEmpty()) return false;

        // Count-based alternatives often wrap the Ability list onto the following line.
        if (currentField.equals("Prereqs")
                && rawPrereqs.trim().matches("(?is).*\\bor\\s+any\\s+\\d+$")) {
            return false;
        }

        if (isKnownPrerequisiteContinuation(trimmed, currentField, rawPrereqs, knownCharmNames))
            return false;

        // ALL CAPS lines are usually headers or sidebars
        if (trimmed.equals(trimmed.toUpperCase(Locale.ROOT)) && trimmed.length() > 5) {
            // Ignore known page junk that isn't a real description or header
            if (isSidebarLine(trimmed)) return false;
            return true;
        }

        // If we have prerequisites (the last likely field),
        // the next non-metadata line is likely the description.
        if (currentField.equals("Prereqs") && !rawPrereqs.isEmpty()) {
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

        return trimmed.startsWith("The ")
                || trimmed.startsWith("This ")
                || trimmed.startsWith("If ")
                || trimmed.startsWith("When ")
                || trimmed.startsWith("A ")
                || trimmed.startsWith("An ")
                || trimmed.startsWith("Solar ")
                || trimmed.startsWith("Lawgiver ")
                || trimmed.startsWith("Exalt ")
                || trimmed.startsWith("Once ")
                || trimmed.startsWith("After ")
                || trimmed.startsWith("At ")
                || trimmed.startsWith("By ")
                || trimmed.startsWith("With ")
                || trimmed.startsWith("Cast ")
                || trimmed.startsWith("Solars ")
                || trimmed.startsWith("Drawing ")
                || trimmed.startsWith("Charging ")
                || trimmed.startsWith("Seething ")
                || trimmed.startsWith("Palming ")
                || trimmed.startsWith("Honing ")
                || trimmed.startsWith("Clearing ")
                || trimmed.startsWith("While ")
                || trimmed.startsWith("To ")
                || trimmed.startsWith("Holding ")
                || trimmed.startsWith("Sensing ")
                || trimmed.startsWith("Through ")
                || trimmed.startsWith("Even ")
                || trimmed.startsWith("Like ")
                || trimmed.startsWith("Accepting ")
                || trimmed.startsWith("Given ")
                || trimmed.startsWith("Tuning ")
                || trimmed.startsWith("Homing ")
                || trimmed.startsWith("Channeling ")
                || trimmed.startsWith("During ")
                || trimmed.startsWith("Throughout ")
                || trimmed.startsWith("Under ")
                || trimmed.startsWith("Across ")
                || trimmed.startsWith("Within ")
                || trimmed.startsWith("Upon ")
                || trimmed.startsWith("Because ")
                || trimmed.startsWith("Since ")
                || trimmed.startsWith("Characters ")
                || trimmed.startsWith("Sometimes ")
                || trimmed.startsWith("Striking ")
                || trimmed.startsWith("Summoning ")
                || trimmed.startsWith("Fearless ")
                || trimmed.startsWith("Racing ")
                || trimmed.startsWith("Attuned ")
                || trimmed.startsWith("Striving ")
                || trimmed.startsWith("Meditating ")
                || trimmed.startsWith("It is ")
                || trimmed.startsWith("Using ")
                || trimmed.startsWith("Focusing ")
                || trimmed.startsWith("Relentless ")
                || trimmed.startsWith("Once per ")
                || trimmed.startsWith("In ")
                || trimmed.startsWith("Lightening ")
                || trimmed.startsWith("Locked ")
                || trimmed.startsWith("Hardening ")
                || trimmed.startsWith("Empowered ")
                || trimmed.startsWith("As ")
                || trimmed.startsWith("Tearing ")
                || trimmed.startsWith("Hers ")
                || trimmed.startsWith("Feeling ")
                || trimmed.startsWith("Driven ")
                || trimmed.startsWith("Ripping ")
                || trimmed.startsWith("Tossing ")
                || trimmed.startsWith("Assuming ")
                || trimmed.startsWith("Lifting ")
                || trimmed.startsWith("Pulling ")
                || trimmed.startsWith("That’s ")
                || trimmed.startsWith("Note: ");
    }

    private boolean isKnownPrerequisiteContinuation(
            String line, String currentField, String rawPrereqs, Set<String> knownCharmNames) {
        if (!currentField.equals("Prereqs") || rawPrereqs.isBlank()) return false;

        int lastComma = rawPrereqs.lastIndexOf(',');
        String trailingPrerequisite = rawPrereqs.substring(lastComma + 1).trim();
        if (trailingPrerequisite.isEmpty()) {
            if (!rawPrereqs.trim().endsWith(",")) return false;
            String[] continuedPrerequisites = line.split(",");
            if (continuedPrerequisites.length == 0) return false;
            for (String prerequisite : continuedPrerequisites) {
                if (!matchesOrStartsKnownCharmName(knownCharmNames, prerequisite.trim()))
                    return false;
            }
            return true;
        }

        String[] continuedParts = line.split(",");
        String firstPart = continuedParts[0].trim();
        String separator = trailingPrerequisite.endsWith("-") ? "" : " ";
        String completedName = trailingPrerequisite + separator + firstPart;
        if (!matchesOrStartsKnownCharmName(knownCharmNames, completedName)) return false;

        // A comma-separated continuation may include additional prerequisites. Keep the line
        // in metadata only when each remaining item matches or begins an extracted Charm name.
        for (int i = 1; i < continuedParts.length; i++) {
            if (!matchesOrStartsKnownCharmName(knownCharmNames, continuedParts[i].trim()))
                return false;
        }
        return true;
    }

    private boolean matchesOrStartsKnownCharmName(Set<String> knownCharmNames, String candidate) {
        String normalized = normalizeCharmName(candidate).replaceAll("[-\\u00AD]$", "");
        String compactCandidate = normalized.replaceAll("\\s+", "");
        if (compactCandidate.isEmpty()) return false;
        return knownCharmNames.stream()
                .anyMatch(name -> {
                    String compactName = normalizeCharmName(name).replaceAll("\\s+", "");
                    return compactName.startsWith(compactCandidate);
                });
    }

    private boolean isExactKnownCharmName(String candidate, Set<String> knownCharmNames) {
        String normalized = normalizeCharmName(candidate);
        return knownCharmNames.stream()
                .anyMatch(name -> normalizeCharmName(name).equals(normalized));
    }

    private String canonicalKnownCharmName(String candidate, Set<String> knownCharmNames) {
        String normalized = normalizeCharmName(candidate);
        return knownCharmNames.stream()
                .filter(name -> normalizeCharmName(name).equals(normalized))
                .findFirst()
                .orElse(candidate);
    }

    private List<String> splitPrerequisiteNames(String prerequisites, Set<String> knownCharmNames) {
        String[] pieces = prerequisites.split(",", -1);
        List<String> names = new ArrayList<>();
        for (int start = 0; start < pieces.length; ) {
            StringBuilder candidate = new StringBuilder();
            String matchedName = null;
            int matchedEnd = start;
            for (int end = start; end < pieces.length; end++) {
                if (end > start) candidate.append(", ");
                candidate.append(pieces[end].trim());
                String possibleName = candidate.toString().trim();
                if (!possibleName.isEmpty()
                        && isExactKnownCharmName(possibleName, knownCharmNames)) {
                    matchedName = canonicalKnownCharmName(possibleName, knownCharmNames);
                    matchedEnd = end;
                }
            }
            if (matchedName != null) {
                names.add(matchedName);
                start = matchedEnd + 1;
            } else {
                names.add(pieces[start].trim());
                start++;
            }
        }
        return names;
    }

    private boolean isMetadataSidebarHeader(String line) {
        return Set.of(
                        "SCENE OF DESTRUCTION",
                        "MIXING STYLES",
                        "…WHAT?",
                        "ON TWISTED WORDS TECHNIQUE")
                .contains(line.toUpperCase(Locale.ROOT));
    }

    private String normalizeCharmName(String name) {
        String normalized =
                name.replaceAll("[-\\u00AD]\\s*(?=[a-z])", "")
                        .replaceAll("[-\\u00AD]\\s*(?=[A-Z])", " ")
                        .replaceAll("\\s+", " ")
                        .trim()
                        .toLowerCase(Locale.ROOT);
        if (normalized.equals("crippling pressure point attack")) {
            return "crippling pressure point strike";
        }
        return normalized;
    }

    @Override
    protected String cleanDescription(String text) {
        text = removeKnownSidebarInterleaving(text);

        // Surgical sidebar removal for Core book
        // Handles sidebars which often interrupt mid-sentence or mid-word.
        text = text.replaceAll("(?s)WHEN DO I NEED TO AIM\\?.*?waive the aim action\\.", "");
        text =
                text.replaceAll(
                        "(?s)WHEN DO I NEED TO AIM\\?.*?(?=laden shot|CHAPTER|EX3|\\d{3}\\n)", "");
        text =
                text.replaceAll(
                        "(?s)MASTER’S HAND: SOLAR MASTERY AND TERRESTRIAL"
                                + " EFFECTS.*?(?=CHAPTER|EX3|\\d{3})",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON TEN OX MEDITATION.*?(?=on her next turn|ment action for the"
                                + " round|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON HUNDRED SHADOW WAYS.*?(?=applicable|On her next|On the"
                                + " next|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        // Awareness sidebars
        text =
                text.replaceAll(
                        "(?s)ON\\s+SURPRISE\\s+ANTICIPATION\\s+METHOD.*?(?=The Iron"
                                + " Wolf|CHAPTER|EX3|\\d{3}\\n"
                                + ")",
                        "");
        text =
                text.replaceAll(
                        "(?s)That’s\\s+not\\s+a\\s+typo.*?investment\\s+of\\s+experience\\s+points\\.?",
                        "");
        text =
                text.replaceAll(
                        "(?s)SPACE-SAVING\\s+CONCESSION.*?extends\\s+all\\s+of\\s+them\\.", "");

        // Brawl sidebars
        text =
                text.replaceAll(
                        "(?s)AN\\s+EXAMPLE\\s+OF\\s+FALLING\\s+HAMMER\\s+STRIKE.*?her\\s+next\\s+attack\\.",
                        "");
        text =
                text.replaceAll(
                        "(?s)ON\\s+THUNDERCLAP\\s+RUSH\\s+ATTACK.*?before\\s+she\\s+makes\\s+her\\s+attack\\s+roll\\.",
                        "");
        text =
                text.replaceAll(
                        "(?s)FELLING\\s+GIGANTIC\\s+FOES.*?grapple\\s+gigantic\\s+foes\\s+in\\s+the\\s+first\\s+place\\.?",
                        "");

        // Craft sidebars
        text =
                text.replaceAll(
                        "(?s)ON\\s+POINT-GENERATING\\s+CHARMS.*?use\\s+Craft\\s+intermittently\\.",
                        "");
        text = text.replaceAll("(?s)SHOCKWAVE\\s+TECHNIQUE.*?target\\s+is\\s+thrown\\.", "");

        // Correct a small set of source/PDF transcription errors that otherwise become
        // misleading in the imported Charm descriptions. Keep these exact and auditable.
        text = text.replace("Brawlbased", "Brawl-based");
        text = text.replace("succesful strike", "successful strike");
        text = text.replace("for every two success,", "for every two successes,");
        text = text.replace("but if can be reset if", "but can be reset if");
        text = text.replace("Dvine Mantle", "Divine Mantle");
        text = text.replace("the initiate’s roll", "the initiator’s roll");
        text =
                text.replaceAll(
                        "(?i)\\[Social or Mental\\s+Attribute\\]", "[Social or Mental Attribute]");

        // PDF bullet glyph extraction can leave an ASCII bell control character after the
        // visible bullet. It is not meaningful description content.
        text = text.replace("\u0007", "");

        text = super.cleanDescription(text);
        // Base cleanup can resume after an uppercase sidebar heading and inadvertently retain
        // its mixed-case body. Apply source-specific block rules to the cleaned result as well.
        text = removeKnownSidebarInterleaving(text);
        text = text.replace("Brawlbased", "Brawl-based");
        text = text.replace("control  of a grapple", "control of a grapple");
        text =
                text.replaceAll(
                        "(?i)\\b(Archery|Athletics|Awareness|Brawl|Bureaucracy|Craft|Dodge|"
                                + "Integrity|Investigation|Larceny|Linguistics|Lore|Medicine|"
                                + "Melee|Occult|Performance|Presence|Resistance|Ride|Sail|"
                                + "Socialize|Stealth|Survival|Thrown|War|Essence)-?based\\b",
                        "$1-based");
        return text.replace("\u0007", "")
                .replace("witheringonly", "withering-only")
                .replaceAll("\\(Stamina\\s+\\+ Resistance\\)", "(Stamina + Resistance)");
    }

    private String removeKnownSidebarInterleaving(String text) {
        // These rules remove editorial callouts which PDFBox interleaves with body text.
        // Lookahead anchors preserve the Charm prose on either side of the callout.
        text =
                text.replaceAll(
                        "(?is)WRITTEN\\s+VS\\.\\s+SPOKEN\\s+EFFECTS.*?(?=transcribe a rapid"
                                + " conversation between multiple parties\\.)",
                        "");
        text =
                text.replaceAll(
                        "(?is)ARTISTIC TALENT:\\s*LINGUISTICS OR CRAFT\\?.*?(?=At Linguistics"
                                + " 5\\+)",
                        "");
        text = text.replaceAll("(?is)THAT BURNING QUESTION\\s*Q:.*?A:\\s*You tell me\\.\\s*", "");
        text =
                text.replaceAll(
                        "(?is)crown by vanishing from the minds of her subjects\\. This Charm is"
                                + " not selective\\. Until the Solar voluntarily terminates the"
                                + " Charm, everyone forgets her\\.",
                        "");
        text =
                text.replaceAll(
                        "(?is)\\s+but those powers aren’t necessarily called out in the text\\..*$",
                        "");
        text =
                text.replaceAll(
                        "(?is)op-\\s*ON FIVEFOLD BULWARK STANCE.*?ponent in the first round",
                        "opponent in the first round");
        text =
                text.replaceAll(
                        "(?is)\\s+mentarily blanks out a character’s mind, erasing his social"
                                + " impetus\\..*$",
                        "");
        text =
                text.replaceAll(
                        "(?is)ON INFECTIOUS ZEALOTRY APPROACH.*?without a Resolve check\\.", "");
        text = text.replaceAll("(?is)^\\s*Supreme Masterwork Focus \\(x2\\)\\s*", "");
        text =
                text.replaceAll(
                        "(?is)FATE OF THE MIDDLEMARCHES.*?(?=The Solar can uplift another"
                                + " Lawgiver)",
                        "");
        text = text.replaceAll("(?is)DON’T GET STAGE FRIGHT.*?page 221\\.", "");
        text =
                text.replaceAll(
                        "(?is)REMEMBER THE RED RULE!?\\s*.*?(?=The Lawgiver sits at the cycle of"
                                + " events)",
                        "");
        text =
                text.replaceAll(
                        "(?is)ON DESTINY-MANIFESTING METHOD.*?(?=This Charm may be repurchased for"
                                + " every ten different Charms)",
                        "");
        text =
                text.replaceAll(
                        "(?is)\\s+which she derived this Charm\\. This means, literally,.*?(?=This"
                                + " Charm may be repurchased for every ten different Charms)",
                        "\n\n");
        text = text.replaceAll("(?is)EXAMPLE HAZARD.*?has bested\\.", "");
        text =
                text.replaceAll(
                        "(?is)SOCIETAL INFLUENCE AND GROUP DYNAMICS.*?(?=Special rules:)", "");
        text = text.replaceAll("(?is)PERSONAS AND LIMIT BREAK.*?$", "");
        text = text.replaceAll("(?is)PERSONAS: RULES AND LIMITATIONS.*?$", "");
        text =
                text.replaceAll(
                        "(?is)A FAMILIAR INVESTMENT.*?(?=These successes directly counter)", "");
        text = text.replaceAll("(?is)ELECTED TARGETS.*?(?=they may die standing up)", "");
        text =
                text.replaceAll(
                        "(?is)\\n\\s*T\\s+he neighborhood had once been an affluent district.*$",
                        "");
        return text;
    }

    private void repairKnownDescriptionFlow(List<Map<String, Object>> charms) {
        // PDFBox interleaves the end of Divine Mantle's right-column rules with the next
        // Charm in reading order. Move that exact paragraph back to its owning Charm rather
        // than dropping it or leaving it in Body-Restoring Benison.
        Map<String, Object> divineMantle = findCharm(charms, "Divine Mantle");
        Map<String, Object> bodyRestoring = findCharm(charms, "Body-Restoring Benison");
        if (divineMantle == null || bodyRestoring == null) return;

        String bodyText = String.valueOf(bodyRestoring.get("fullText"));
        String continuationStart = "If a spirit recognizes the Lawgiver as king";
        int continuationIndex = bodyText.indexOf(continuationStart);
        if (continuationIndex < 0) return;

        String continuation = bodyText.substring(continuationIndex).trim();
        continuation = continuation.replace("Dvine Mantle", "Divine Mantle");
        bodyRestoring.put("fullText", bodyText.substring(0, continuationIndex).trim());
        String mantleText = String.valueOf(divineMantle.get("fullText"));
        divineMantle.put("fullText", mantleText + "\n\n" + continuation);
    }

    private Map<String, Object> findCharm(List<Map<String, Object>> charms, String name) {
        return charms.stream()
                .filter(charm -> name.equals(charm.get("name")))
                .findFirst()
                .orElse(null);
    }

    private int parseNumber(String val) {
        if (val == null) return 0;
        switch (val.toLowerCase(Locale.ROOT)) {
            case "one":
                return 1;
            case "two":
                return 2;
            case "three":
                return 3;
            case "four":
                return 4;
            case "five":
                return 5;
            case "six":
                return 6;
            case "seven":
                return 7;
            case "eight":
                return 8;
            case "nine":
                return 9;
            case "ten":
                return 10;
            default:
                try {
                    return Integer.parseInt(val);
                } catch (NumberFormatException e) {
                    return 0;
                }
        }
    }

    private Map<String, Object> countFromAbilitiesRule(int count, String scope) {
        if (count <= 0 || scope.toLowerCase(Locale.ROOT).contains("essence")) return null;
        String normalizedScope = scope.replaceAll("(?i)\\s+or\\s+", "|");
        List<String> abilities = new ArrayList<>();
        for (String part : normalizedScope.split("\\s*,\\s*|\\|")) {
            String candidate = part.trim();
            if (candidate.isEmpty()) continue;
            String ability =
                    ABILITIES.stream()
                            .filter(a -> a.equalsIgnoreCase(candidate))
                            .findFirst()
                            .orElse(null);
            if (ability == null) return null;
            abilities.add(ability);
        }
        if (abilities.isEmpty()) return null;
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("type", "countFromAbilities");
        rule.put("abilities", abilities);
        rule.put("count", count);
        return rule;
    }
}
