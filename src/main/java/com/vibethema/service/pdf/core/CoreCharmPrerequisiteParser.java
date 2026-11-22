package com.vibethema.service.pdf.core;

import static com.vibethema.service.pdf.core.CoreCharmExtractor.ABILITIES;

import com.vibethema.model.mystic.PrerequisiteRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Interprets the prerequisite text before Charm IDs can be resolved. */
final class CoreCharmPrerequisiteParser {
    sealed interface Requirement permits NamedCharms, EssenceQualifiedCharms, FixedRule {}

    record NamedCharms(List<String> names, int minimumCount) implements Requirement {}

    record EssenceQualifiedCharms(String ability, int minimumEssence, int count)
            implements Requirement {}

    record FixedRule(PrerequisiteRule rule) implements Requirement {}

    record Alternative(String normal, String alternate) {}

    record Parsed(List<Requirement> requirements, Alternative alternative, String sourceText) {}

    private final Map<String, String> canonicalNames = new HashMap<>();
    private final NavigableSet<String> compactNames = new TreeSet<>();
    private final String sourceId;

    CoreCharmPrerequisiteParser(Set<String> knownCharmNames, String sourceId) {
        for (String name : knownCharmNames) {
            String normalized = normalizeCharmName(name);
            canonicalNames.putIfAbsent(normalized, name);
            compactNames.add(normalized.replace(" ", ""));
        }
        this.sourceId = sourceId;
    }

    Parsed parse(String rawPrereqs, String ability) {
        List<Requirement> requirements = new ArrayList<>();
        Alternative alternative = null;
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

            // Charm names can themselves contain commas, such as "One Weapon, Two Blows".
            // Prefer an exact extracted Charm name before treating commas as separators.
            if (isExactKnownCharmName(cleanPrereqs)) {
                requirements.add(new NamedCharms(List.of(cleanPrereqs), 0));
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
                    alternative =
                            new Alternative(
                                    "any 1 " + canonicalAbility + " Charms",
                                    canonicalAbility + " as Caste or Favored");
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
                if (isExactKnownCharmName(firstCharm) && isExactKnownCharmName(secondCharm)) {
                    alternative = new Alternative(firstCharm, secondCharm);
                    cleanPrereqs = "";
                }
            }

            Matcher anySingleAbility =
                    Pattern.compile("(?i)^(?:ten|10) charms from any one ability$")
                            .matcher(cleanPrereqs);
            if (anySingleAbility.find()) {
                requirements.add(new FixedRule(PrerequisiteRule.countFromSingleAbility(10)));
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
                requirements.add(
                        new EssenceQualifiedCharms(
                                essenceThresholdCountMatcher.group(3).trim(),
                                Integer.parseInt(essenceThresholdCountMatcher.group(2)),
                                parseNumber(essenceThresholdCountMatcher.group(1))));
                cleanPrereqs = "";
            }

            if (mandatoryCountMatcher.find()) {
                PrerequisiteRule countRule =
                        countFromAbilitiesRule(
                                parseNumber(mandatoryCountMatcher.group(2)),
                                mandatoryCountMatcher.group(3));
                if (countRule != null) {
                    requirements.add(
                            new NamedCharms(List.of(mandatoryCountMatcher.group(1).trim()), 0));
                    requirements.add(new FixedRule(countRule));
                    cleanPrereqs = "";
                }
            } else {
                Matcher countMatcher =
                        Pattern.compile(
                                        "(?i)^Any\\s+(one|two|three|four|five|six|seven|eight|nine|ten|\\d+)\\s+(.+?)\\s+Charms?$")
                                .matcher(cleanPrereqs);
                if (countMatcher.find()) {
                    PrerequisiteRule countRule =
                            countFromAbilitiesRule(
                                    parseNumber(countMatcher.group(1)), countMatcher.group(2));
                    if (countRule != null) {
                        requirements.add(new FixedRule(countRule));
                        cleanPrereqs = "";
                    }
                }
                if (!cleanPrereqs.isEmpty()) {
                    Matcher anyAbilityMatcher =
                            Pattern.compile("(?i)^Any\\s+(.+?)\\s+Charms?$").matcher(cleanPrereqs);
                    if (anyAbilityMatcher.find()) {
                        PrerequisiteRule countRule =
                                countFromAbilitiesRule(1, anyAbilityMatcher.group(1));
                        if (countRule != null) {
                            requirements.add(new FixedRule(countRule));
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
                alternative =
                        new Alternative(
                                bridgeMatcher.group(1).trim(),
                                "any "
                                        + bridgeMatcher.group(2)
                                        + " "
                                        + bridgeMatcher.group(3).trim());
                rawPrereqs = "";
                requirements.clear();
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
                requirements.add(
                        new NamedCharms(
                                List.of(
                                        "Keen Sight Technique",
                                        "Keen Hearing and Touch Technique",
                                        "Keen Taste and Smell Technique"),
                                parseNumber(keenMatcher.group(1))));
            } else if (nonExcellencyAbilityMatcher.find()) {
                String mandatoryName = nonExcellencyAbilityMatcher.group(1).trim();
                requirements.add(new NamedCharms(List.of(mandatoryName), 0));
                requirements.add(
                        new FixedRule(
                                PrerequisiteRule.countFromAbilities(
                                        List.of(nonExcellencyAbilityMatcher.group(3).trim()),
                                        Integer.parseInt(nonExcellencyAbilityMatcher.group(2)),
                                        List.of(
                                                CoreCharmExtractor.charmId(
                                                        sourceId, mandatoryName, ability)),
                                        true)));
            } else if (complexMatcher.find()) {
                String mandatoryName = complexMatcher.group(1).trim();
                String fullMatch = complexMatcher.group(0).toLowerCase(Locale.ROOT);
                boolean nonExcellency =
                        fullMatch.contains("non-excellency")
                                || fullMatch.contains("non-ex-cellency")
                                || fullMatch.contains("non-ex- cellency");

                requirements.add(new NamedCharms(List.of(mandatoryName), 0));
                // Preserve the unresolved reference for count scopes the parser does not know.
                String flags = nonExcellency ? "|non-Excellency" : "";
                String unresolvedName = "__OTHERS_EXCEPT:" + mandatoryName + flags + "__";
                requirements.add(
                        new NamedCharms(
                                List.of(unresolvedName),
                                Integer.parseInt(complexMatcher.group(2))));
            } else {
                // Split on commas except when adjacent comma-delimited pieces form one
                // extracted Charm name, such as "One Weapon, Two Blows".
                for (String p : splitPrerequisiteNames(cleanPrereqs, false)) {
                    String trimmed = p.replaceAll("\\s+", " ").trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("The ") || trimmed.length() > 100)
                        continue;

                    // The Core PDF misnames Crippling Pressure-Point Strike as
                    // "Crippling Pressure-Point Attack" in Essence Venom Strike's prereqs.
                    trimmed = canonicalKnownCharmName(trimmed);

                    Matcher countMatcher = Pattern.compile("(.*?) \\(x(\\d+)\\)").matcher(trimmed);
                    if (countMatcher.find()) {
                        requirements.add(
                                new NamedCharms(
                                        List.of(countMatcher.group(1).trim()),
                                        Integer.parseInt(countMatcher.group(2))));
                    } else {
                        requirements.add(new NamedCharms(List.of(trimmed), 0));
                    }
                }
            }
        }

        return new Parsed(requirements, alternative, rawPrereqs.trim());
    }

    boolean isKnownContinuation(String line, String rawPrereqs) {
        if (rawPrereqs.isBlank()) return false;

        String joined = rawPrereqs + " " + line;
        int comma = rawPrereqs.lastIndexOf(',');
        while (true) {
            List<String> names = splitPrerequisiteNames(joined.substring(comma + 1), true);
            if (!names.isEmpty() && names.stream().allMatch(this::matchesOrStartsKnownCharmName)) {
                return true;
            }
            if (comma < 0) return false;
            // A comma can be part of the wrapped name. Try the preceding boundary as well.
            comma = rawPrereqs.lastIndexOf(',', comma - 1);
        }
    }

    private boolean matchesOrStartsKnownCharmName(String candidate) {
        String normalized = normalizeCharmName(candidate).replaceAll("[-\\u00AD]$", "");
        String compactCandidate = normalized.replace(" ", "");
        if (compactCandidate.isEmpty()) return false;
        String next = compactNames.ceiling(compactCandidate);
        return next != null && next.startsWith(compactCandidate);
    }

    private boolean isExactKnownCharmName(String candidate) {
        return canonicalNames.containsKey(normalizeCharmName(candidate));
    }

    private String canonicalKnownCharmName(String candidate) {
        return canonicalNames.getOrDefault(normalizeCharmName(candidate), candidate);
    }

    private List<String> splitPrerequisiteNames(
            String prerequisites, boolean allowPartialLastName) {
        String[] pieces = prerequisites.split(",", allowPartialLastName ? 0 : -1);
        List<String> names = new ArrayList<>();
        for (int start = 0; start < pieces.length; ) {
            StringBuilder candidate = new StringBuilder();
            String matchedName = null;
            int matchedEnd = start;
            for (int end = start; end < pieces.length; end++) {
                if (end > start) candidate.append(", ");
                candidate.append(pieces[end].trim());
                String possibleName = candidate.toString().trim();
                String canonicalName = canonicalNames.get(normalizeCharmName(possibleName));
                if (canonicalName != null
                        || (allowPartialLastName
                                && end == pieces.length - 1
                                && matchesOrStartsKnownCharmName(possibleName))) {
                    matchedName = canonicalName != null ? canonicalName : possibleName;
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

    private static String normalizeCharmName(String name) {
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

    private PrerequisiteRule countFromAbilitiesRule(int count, String scope) {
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
        return PrerequisiteRule.countFromAbilities(abilities, count);
    }
}
