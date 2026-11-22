package com.vibethema.service.pdf.core;

import static com.vibethema.service.pdf.core.CoreCharmExtractor.ABILITIES;
import static com.vibethema.service.pdf.core.CoreCharmExtractor.charmId;

import com.vibethema.model.mystic.PrerequisiteRule;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteParser.Alternative;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteParser.EssenceQualifiedCharms;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteParser.FixedRule;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteParser.NamedCharms;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteParser.Requirement;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Resolves references against the complete set of Core Charms. */
final class CoreCharmPrerequisiteResolver {
    record Resolved(PrerequisiteRule rule, List<String> warnings, String rawData) {}

    private static final Pattern COUNT_ALTERNATIVE =
            Pattern.compile("(?i)^(.+?)\\s+or\\s+any\\s+(\\d+)\\s+(.+)$");

    private final String sourceId;
    private final List<ParsedCharm> charms;
    private final Map<String, ParsedCharm> charmsById = new HashMap<>();
    private final Map<String, ParsedCharm> charmsByAbilityAndName = new HashMap<>();
    private final Map<String, ParsedCharm> charmsByName = new HashMap<>();

    CoreCharmPrerequisiteResolver(String sourceId, List<ParsedCharm> charms) {
        this.sourceId = sourceId;
        this.charms = charms;
        Set<String> ambiguousKeys = new HashSet<>();
        Set<String> ambiguousNames = new HashSet<>();
        for (ParsedCharm charm : charms) {
            charmsById.put(charm.id(), charm);
            String key = abilityAndName(charm.ability(), charm.name());
            if (charmsByAbilityAndName.putIfAbsent(key, charm) != null) ambiguousKeys.add(key);
            String name = compactName(charm.name());
            ParsedCharm existing = charmsByName.putIfAbsent(name, charm);
            if (existing != null && !existing.id().equals(charm.id())) ambiguousNames.add(name);
        }
        ambiguousKeys.forEach(charmsByAbilityAndName::remove);
        ambiguousNames.forEach(charmsByName::remove);
    }

    Map<String, Resolved> resolve() {
        Map<String, Resolved> resolved = new HashMap<>();
        for (ParsedCharm charm : charms) {
            resolved.put(charm.id(), resolve(charm));
        }
        for (Resolved charm : resolved.values()) {
            expandRuleExclusions(charm.rule(), resolved);
        }
        return resolved;
    }

    private Resolved resolve(ParsedCharm charm) {
        String rawData = normalizeRawPrerequisiteSpacing(charm);
        List<String> warnings = new ArrayList<>();
        var parsed = charm.prerequisites();
        Alternative alternative = parsed.alternative();
        if (charm.keywords().stream().anyMatch(k -> k.equalsIgnoreCase("Bridge"))) {
            Alternative fromRawData = extractBridgeFromRawData(rawData);
            if (fromRawData != null) {
                alternative = fromRawData;
            } else if (alternative == null) {
                alternative =
                        countAlternative(
                                parsed.sourceText().replaceAll("[-\\u00AD]\\s*(?=[a-z])", ""));
            }
        }
        if (alternative == null
                && parsed.requirements().size() == 1
                && parsed.requirements().getFirst() instanceof NamedCharms named
                && named.names().size() == 1) {
            alternative = countAlternative(named.names().getFirst().trim());
        }

        if (alternative != null) {
            var normal = ruleFromText(alternative.normal(), charm.ability(), warnings);
            var alternate = ruleFromText(alternative.alternate(), charm.ability(), warnings);
            return new Resolved(
                    PrerequisiteRule.anyOf(List.of(normal, alternate)), warnings, rawData);
        }

        List<PrerequisiteRule> rules = new ArrayList<>();
        for (Requirement requirement : parsed.requirements()) {
            rules.add(resolveRequirement(requirement, charm, warnings));
        }
        return new Resolved(PrerequisiteRule.allOf(rules), warnings, rawData);
    }

    private PrerequisiteRule resolveRequirement(
            Requirement requirement, ParsedCharm charm, List<String> warnings) {
        return switch (requirement) {
            case FixedRule fixed -> fixed.rule();
            case EssenceQualifiedCharms qualified -> {
                List<String> eligibleIds =
                        charms.stream()
                                .filter(c -> qualified.ability().equalsIgnoreCase(c.ability()))
                                .filter(c -> c.minEssence() >= qualified.minimumEssence())
                                .map(ParsedCharm::id)
                                .filter(id -> !id.equals(charm.id()))
                                .toList();
                yield PrerequisiteRule.countOf(eligibleIds, qualified.count());
            }
            case NamedCharms named -> {
                List<String> ids =
                        named.names().stream()
                                .map(name -> resolveCharmId(name, charm.ability(), warnings))
                                .toList();
                yield named.minimumCount() > 0
                        ? PrerequisiteRule.countOf(ids, named.minimumCount())
                        : PrerequisiteRule.allOf(
                                ids.stream().map(PrerequisiteRule::charm).toList());
            }
        };
    }

    private PrerequisiteRule ruleFromText(String text, String ability, List<String> warnings) {
        if (text.isBlank() || text.equalsIgnoreCase("none")) {
            return PrerequisiteRule.allOf(List.of());
        }
        Matcher casteFavoredAbility =
                Pattern.compile("(?i)^(.+?)\\s+as\\s+Caste\\s+or\\s+Favored$").matcher(text.trim());
        if (casteFavoredAbility.find()) {
            String abilityName = casteFavoredAbility.group(1).trim();
            String canonicalAbility =
                    ABILITIES.stream()
                            .filter(a -> a.equalsIgnoreCase(abilityName))
                            .findFirst()
                            .orElse(null);
            if (canonicalAbility != null) {
                return PrerequisiteRule.predicate("abilityIsCasteOrFavored:" + canonicalAbility, 1);
            }
        }
        if (text.contains(",")
                && !text.toLowerCase(Locale.ROOT).matches("(?s).*\\bany\\s+\\d+\\b.*")) {
            List<PrerequisiteRule> requirements =
                    Arrays.stream(text.split(","))
                            .map(String::trim)
                            .filter(part -> !part.isEmpty())
                            .map(part ->
                                    PrerequisiteRule.charm(resolveCharmId(part, ability, warnings)))
                            .toList();
            return PrerequisiteRule.allOf(requirements);
        }
        Matcher any = Pattern.compile("(?i)any (\\d+) (.+)$").matcher(text.trim());
        if (any.find()) {
            int count = Integer.parseInt(any.group(1));
            String scope = any.group(2).trim().replaceFirst("(?i)\\s+charms?$", "").trim();
            if (scope.isEmpty()
                    || scope.equalsIgnoreCase("charms")
                    || scope.equalsIgnoreCase("one ability")
                    || scope.equalsIgnoreCase("any one ability")) {
                return PrerequisiteRule.countFromSingleAbility(count);
            }
            if (scope.toLowerCase(Locale.ROOT).contains("that reflect")) {
                return PrerequisiteRule.predicate("reflectsSelectedPrinciple", count);
            }
            if (scope.equalsIgnoreCase("caste"))
                return PrerequisiteRule.predicate("casteCharms", count);
            if (scope.equalsIgnoreCase("social"))
                scope = "Bureaucracy|Linguistics|Performance|Presence|Socialize";
            if (scope.equalsIgnoreCase("martial arts")) scope = "Martial Arts";
            scope = scope.replaceAll("(?i)\\s+or\\s+", "|");
            List<String> abilities =
                    Arrays.stream(scope.split("\\s*,\\s*|\\|"))
                            .map(String::trim)
                            .filter(name -> !name.isEmpty())
                            .toList();
            return PrerequisiteRule.countFromAbilities(abilities, count);
        }
        return PrerequisiteRule.charm(resolveCharmId(text.trim(), ability, warnings));
    }

    private String resolveCharmId(String name, String ability, List<String> warnings) {
        String id = charmId(sourceId, name.replaceAll("\\s+", " ").trim(), ability);
        if (charmsById.containsKey(id)) return id;
        ParsedCharm match = charmsByAbilityAndName.get(abilityAndName(ability, name));
        if (match == null) match = charmsByName.get(compactName(name));
        if (match != null) return match.id();
        warnings.add("Unresolved prerequisite: " + name);
        return id;
    }

    private static Alternative extractBridgeFromRawData(String rawData) {
        // Bridge alternatives end with "Charms" or "Principle". Stop there so wrapped
        // prerequisite metadata cannot absorb the following description.
        Matcher header =
                Pattern.compile(
                                "(?is)Prerequisite"
                                    + " Charms:\\s*(.*?(?:Charms\\s+that\\s+reflect.*?Principle|Charms|Principle))\\b")
                        .matcher(rawData);
        if (!header.find()) return null;
        String text =
                header.group(1)
                        .replaceAll("[-\\u00AD]\\s*(?=[a-z])", "")
                        .replaceAll("\\s+", " ")
                        .trim();
        if (text.toLowerCase(Locale.ROOT).startsWith("none ")) text = text.substring(5).trim();
        if (text.toLowerCase(Locale.ROOT).startsWith("or any ")) text = "None " + text;
        return countAlternative(text);
    }

    private static Alternative countAlternative(String text) {
        Matcher matcher = COUNT_ALTERNATIVE.matcher(text);
        return matcher.find()
                ? new Alternative(
                        matcher.group(1).trim(),
                        "any " + matcher.group(2) + " " + matcher.group(3).trim())
                : null;
    }

    private String normalizeRawPrerequisiteSpacing(ParsedCharm charm) {
        String rawData = charm.rawData();
        Matcher matcher =
                Pattern.compile("(?m)(Prerequisite Charms:\\s*)([^\\r\\n]*)").matcher(rawData);
        if (!matcher.find()) return rawData;
        ParsedCharm match =
                charmsByAbilityAndName.get(abilityAndName(charm.ability(), matcher.group(2)));
        if (match == null) return rawData;
        return rawData.substring(0, matcher.start(2))
                + match.name()
                + rawData.substring(matcher.end(2));
    }

    private static String abilityAndName(String ability, String name) {
        return ability.trim().toLowerCase(Locale.ROOT) + "|" + compactName(name);
    }

    private static String compactName(String name) {
        return name.replaceAll("[-\\u00AD\\u2010-\\u2014\\s]+", "").toLowerCase(Locale.ROOT);
    }

    private void expandRuleExclusions(PrerequisiteRule rule, Map<String, Resolved> resolved) {
        if ("countFromAbilities".equals(rule.getType()) && rule.isExcludeExcellencies()) {
            List<List<String>> paths = List.of(List.of());
            for (String excludedId : rule.getExcludedCharmIds()) {
                Resolved excluded = resolved.get(excludedId);
                if (excluded != null) {
                    paths =
                            combinePaths(
                                    paths,
                                    prerequisitePaths(excluded.rule(), resolved, new HashSet<>()));
                }
            }
            rule.setExcludedPrerequisitePaths(paths);
        }
        rule.getRequirements().forEach(child -> expandRuleExclusions(child, resolved));
        rule.getOptions().forEach(child -> expandRuleExclusions(child, resolved));
    }

    private List<List<String>> prerequisitePaths(
            PrerequisiteRule rule, Map<String, Resolved> resolved, Set<String> visiting) {
        return switch (rule.getType()) {
            case "charm" -> pathsForCharm(rule.getCharmId(), resolved, visiting);
            case "allOf" -> {
                List<List<String>> paths = List.of(List.of());
                for (PrerequisiteRule child : rule.getRequirements()) {
                    paths = combinePaths(paths, prerequisitePaths(child, resolved, visiting));
                }
                yield paths;
            }
            case "anyOf" -> {
                List<List<String>> paths = new ArrayList<>();
                for (PrerequisiteRule child : rule.getOptions()) {
                    paths.addAll(prerequisitePaths(child, resolved, visiting));
                }
                yield uniquePaths(paths);
            }
            case "countOf" ->
                    chooseCharmPaths(rule.getCharmIds(), rule.getCount(), resolved, visiting);
            case "countFromAbilities" -> {
                Set<String> abilities =
                        rule.getAbilities().stream()
                                .map(a -> a.toLowerCase(Locale.ROOT))
                                .collect(Collectors.toSet());
                Set<String> excluded = Set.copyOf(rule.getExcludedCharmIds());
                List<String> candidates =
                        charmsById.values().stream()
                                .filter(c ->
                                        abilities.contains(c.ability().toLowerCase(Locale.ROOT)))
                                .filter(c -> !excluded.contains(c.id()))
                                .filter(c ->
                                        !rule.isExcludeExcellencies()
                                                || !c.name()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains("excellency"))
                                .map(ParsedCharm::id)
                                .sorted()
                                .toList();
                yield chooseCharmPaths(candidates, rule.getCount(), resolved, visiting);
            }
            case "countFromSingleAbility" -> {
                Map<String, List<String>> byAbility = new TreeMap<>();
                for (ParsedCharm charm : charmsById.values()) {
                    byAbility
                            .computeIfAbsent(charm.ability(), key -> new ArrayList<>())
                            .add(charm.id());
                }
                List<List<String>> paths = new ArrayList<>();
                for (List<String> candidates : byAbility.values()) {
                    paths.addAll(chooseCharmPaths(candidates, rule.getCount(), resolved, visiting));
                }
                yield uniquePaths(paths);
            }
            default -> List.of(List.of());
        };
    }

    private List<List<String>> pathsForCharm(
            String charmId, Map<String, Resolved> resolved, Set<String> visiting) {
        Resolved charm = resolved.get(charmId);
        if (charm == null || !visiting.add(charmId)) return List.of(List.of(charmId));
        List<List<String>> paths = new ArrayList<>();
        for (List<String> path : prerequisitePaths(charm.rule(), resolved, visiting)) {
            LinkedHashSet<String> completePath = new LinkedHashSet<>();
            completePath.add(charmId);
            completePath.addAll(path);
            paths.add(new ArrayList<>(completePath));
        }
        visiting.remove(charmId);
        return uniquePaths(paths);
    }

    private List<List<String>> chooseCharmPaths(
            List<String> candidates,
            int required,
            Map<String, Resolved> resolved,
            Set<String> visiting) {
        List<List<String>> combinations = new ArrayList<>();
        chooseCombinations(candidates, required, 0, new ArrayList<>(), combinations);
        List<List<String>> paths = new ArrayList<>();
        for (List<String> combination : combinations) {
            List<List<String>> combinationPaths = List.of(List.of());
            for (String charmId : combination) {
                combinationPaths =
                        combinePaths(combinationPaths, pathsForCharm(charmId, resolved, visiting));
            }
            paths.addAll(combinationPaths);
        }
        return paths.isEmpty() ? List.of(List.of()) : uniquePaths(paths);
    }

    private void chooseCombinations(
            List<String> candidates,
            int required,
            int start,
            List<String> selected,
            List<List<String>> result) {
        if (selected.size() == required) {
            result.add(new ArrayList<>(selected));
            return;
        }
        for (int index = start;
                index <= candidates.size() - (required - selected.size());
                index++) {
            selected.add(candidates.get(index));
            chooseCombinations(candidates, required, index + 1, selected, result);
            selected.remove(selected.size() - 1);
        }
    }

    private List<List<String>> combinePaths(List<List<String>> left, List<List<String>> right) {
        List<List<String>> combined = new ArrayList<>();
        for (List<String> leftPath : left) {
            for (List<String> rightPath : right) {
                LinkedHashSet<String> merged = new LinkedHashSet<>(leftPath);
                merged.addAll(rightPath);
                combined.add(new ArrayList<>(merged));
            }
        }
        return uniquePaths(combined);
    }

    private List<List<String>> uniquePaths(List<List<String>> paths) {
        LinkedHashMap<String, List<String>> unique = new LinkedHashMap<>();
        for (List<String> path : paths) {
            List<String> normalized = new ArrayList<>(new LinkedHashSet<>(path));
            List<String> keyParts = new ArrayList<>(normalized);
            Collections.sort(keyParts);
            unique.putIfAbsent(String.join("|", keyParts), normalized);
        }
        return new ArrayList<>(unique.values());
    }
}
