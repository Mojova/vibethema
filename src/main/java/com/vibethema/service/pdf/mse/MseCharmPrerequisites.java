package com.vibethema.service.pdf.mse;

import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.PrerequisiteRule;
import com.vibethema.model.mystic.SolarCharm;
import com.vibethema.model.traits.Ability;
import com.vibethema.service.CharmJson;
import com.vibethema.service.pdf.mse.MseCharmPages.Line;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class MseCharmPrerequisites {
    private static final Pattern COUNT = Pattern.compile("(?i)any (five|5) ([A-Za-z]+) Charms");
    private static final Pattern ALIAS = Pattern.compile("^(.+?) \\(([^()]+)\\)$");
    private static final String REGISTER = "Infinitely-Efficient Register";
    private static final Map<String, String> PRINTED_CORRECTIONS =
            Map.of("anondyneofcelestialdreaming", "anodyneofcelestialdreaming");

    record Resolved(PrerequisiteRule rule, int continuationLines) {}

    private final Map<String, Set<Charm>> byName = new HashMap<>();

    MseCharmPrerequisites(Path core, List<SolarCharm> supplement) throws IOException {
        var codec = new CharmJson();
        try (var files = Files.list(core.resolve("charms/solar"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                for (Charm charm : codec.read(file).charms) index(charm);
            }
        }
        if (!byName.containsKey(key(REGISTER))) {
            throw new IOException(
                    "Reimport the Core Book PDF to install "
                            + REGISTER
                            + ", a prerequisite for Spectacle-Inciting Order.");
        }
        supplement.forEach(this::index);
    }

    private void index(Charm charm) {
        indexName(charm.getName(), charm);
        var alias = ALIAS.matcher(charm.getName());
        if (alias.matches()) {
            indexName(alias.group(1), charm);
            indexName(alias.group(2), charm);
        }
    }

    private void indexName(String name, Charm charm) {
        byName.computeIfAbsent(key(name), ignored -> new LinkedHashSet<>()).add(charm);
    }

    Resolved resolve(String firstLine, Line previous, List<Line> following, SolarCharm charm)
            throws IOException {
        String candidate = firstLine;
        IOException failure;
        // The supplement wraps prerequisite names onto at most two continuation lines.
        // Use the shortest complete expression so rules paragraphs may start on the next line.
        int limit = Math.min(2, following.size());
        for (int i = 0; ; i++) {
            try {
                return new Resolved(parse(candidate, charm), i);
            } catch (IOException e) {
                failure = e;
            }
            if (i == limit || !following.get(i).continues(previous)) break;
            previous = following.get(i);
            candidate += (candidate.endsWith("-") ? "" : " ") + previous.text();
        }
        throw failure;
    }

    private PrerequisiteRule parse(String text, SolarCharm charm) throws IOException {
        if (text.equalsIgnoreCase("None") || (charm.isSpecial() && text.equals("???"))) return null;
        String[] alternatives = text.split("(?i)\\s+or\\s+");
        List<PrerequisiteRule> options = new ArrayList<>();
        for (String alternative : alternatives) {
            var count = COUNT.matcher(alternative);
            if (count.matches()) {
                String scope = count.group(2);
                if (scope.equalsIgnoreCase("Ability") && charm.getKeywords().contains("Bridge")) {
                    options.add(PrerequisiteRule.bridgeFromOtherAbility(charm.getAbility(), 5));
                } else {
                    Ability ability = Ability.fromString(scope);
                    if (ability == null)
                        throw new IOException("Unknown Ability in prerequisite: " + scope);
                    options.add(
                            PrerequisiteRule.countFromAbilities(
                                    List.of(ability.getDisplayName()), 5));
                }
            } else {
                List<PrerequisiteRule> required = new ArrayList<>();
                for (String name : alternative.split(",", -1)) {
                    required.add(PrerequisiteRule.charm(resolveName(name.strip(), charm).getId()));
                }
                options.add(
                        required.size() == 1
                                ? required.getFirst()
                                : PrerequisiteRule.allOf(required));
            }
        }
        return options.size() == 1 ? options.getFirst() : PrerequisiteRule.anyOf(options);
    }

    private Charm resolveName(String name, SolarCharm charm) throws IOException {
        String key = key(name);
        Set<Charm> matches =
                byName.getOrDefault(PRINTED_CORRECTIONS.getOrDefault(key, key), Set.of());
        if (matches.size() == 1 && !matches.contains(charm)) return matches.iterator().next();
        List<Charm> sameAbility =
                matches.stream()
                        .filter(candidate ->
                                !candidate.equals(charm)
                                        && charm.getAbility().equals(candidate.getAbility()))
                        .toList();
        if (sameAbility.size() == 1) return sameAbility.getFirst();
        throw new IOException("Unresolved or ambiguous prerequisite: " + name);
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
