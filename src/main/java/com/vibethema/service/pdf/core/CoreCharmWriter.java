package com.vibethema.service.pdf.core;

import static com.vibethema.service.pdf.core.CoreCharmExtractor.ABILITIES;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.PrerequisiteRule;
import com.vibethema.service.CharmCollection;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.DefinitionId;
import com.vibethema.service.pdf.core.CoreCharmPrerequisiteResolver.Resolved;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/** Writes the existing Core Charm collection format. */
final class CoreCharmWriter {
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final String sourceId;
    private final Path charmsRoot;

    CoreCharmWriter(String sourceId, Path output) {
        this.sourceId = sourceId;
        this.charmsRoot = output.resolve("charms");
    }

    void write(List<ParsedCharm> charms, Map<String, Resolved> prerequisites) throws IOException {
        Path solar = Files.createDirectories(charmsRoot.resolve("solar"));
        Path martialArts = Files.createDirectories(charmsRoot.resolve("martial_arts"));
        CharmDataService.exportSchema(charmsRoot);

        Map<String, List<ParsedCharm>> byAbility =
                charms.stream().collect(Collectors.groupingBy(ParsedCharm::ability));
        for (var collection : byAbility.entrySet()) {
            String ability = collection.getKey();
            boolean martial = !ABILITIES.contains(ability);
            List<ParsedCharm> entries = collection.getValue();
            JsonObject json = new JsonObject();
            json.addProperty("$schema", "../charm-schema.json");
            json.addProperty("version", CharmCollection.VERSION);
            json.addProperty("sourceId", sourceId);
            if (martial)
                json.addProperty("id", DefinitionId.forMartialArtsStyle(sourceId, ability));
            json.addProperty("ability", ability);
            json.addProperty("kind", martial ? "martialArts" : "exalted");
            if (!martial) json.addProperty("exaltType", ExaltType.SOLAR.name());
            JsonArray definitions = new JsonArray();
            Set<String> ids = new HashSet<>();
            for (ParsedCharm charm : entries) {
                if (!ids.add(charm.id()))
                    throw new IOException("Duplicate Core Charm: " + charm.name());
                definitions.add(charmJson(charm, prerequisites.get(charm.id())));
            }
            json.add("charms", definitions);

            String filename = ability.toLowerCase(Locale.ROOT).replace(" ", "-") + ".json";
            Files.writeString((martial ? martialArts : solar).resolve(filename), gson.toJson(json));
        }
    }

    private JsonObject charmJson(ParsedCharm charm, Resolved prerequisites) {
        JsonObject json = new JsonObject();
        json.addProperty("id", charm.id());
        json.addProperty("name", charm.name());
        json.addProperty("minAbility", charm.minAbility());
        if (!charm.additionalAbilityMinimums().isEmpty()) {
            json.add("additionalAbilityMinimums", gson.toJsonTree(charm.additionalAbilityMinimums()));
        }
        json.addProperty("minEssence", charm.minEssence());
        json.addProperty("cost", charm.cost());
        json.addProperty("type", charm.type());
        json.add("keywords", gson.toJsonTree(charm.keywords()));
        json.addProperty("duration", charm.duration());
        json.addProperty("fullText", charm.fullText());
        json.addProperty("rawData", prerequisites.rawData());
        json.add("prerequisites", ruleJson(prerequisites.rule()));
        if (!prerequisites.warnings().isEmpty()) {
            json.add("importWarnings", gson.toJsonTree(prerequisites.warnings()));
        }
        return json;
    }

    // The import format stores only the fields used by each rule type.
    private JsonObject ruleJson(PrerequisiteRule rule) {
        JsonObject json = new JsonObject();
        json.addProperty("type", rule.getType());
        switch (rule.getType()) {
            case "charm" -> json.addProperty("charmId", rule.getCharmId());
            case "allOf" -> json.add("requirements", rulesJson(rule.getRequirements()));
            case "anyOf" -> json.add("options", rulesJson(rule.getOptions()));
            case "countOf" -> {
                json.addProperty("count", rule.getCount());
                json.add("charmIds", gson.toJsonTree(rule.getCharmIds()));
            }
            case "countFromAbilities" -> {
                json.add("abilities", gson.toJsonTree(rule.getAbilities()));
                json.addProperty("count", rule.getCount());
                if (rule.isExcludeExcellencies()) {
                    json.add("excludedCharmIds", gson.toJsonTree(rule.getExcludedCharmIds()));
                    json.addProperty("excludeExcellencies", true);
                    json.add(
                            "excludedPrerequisitePaths",
                            gson.toJsonTree(rule.getExcludedPrerequisitePaths()));
                }
            }
            case "countFromSingleAbility" -> json.addProperty("count", rule.getCount());
            case "countMatchingPredicate" -> {
                json.addProperty("predicate", rule.getPredicate());
                json.addProperty("count", rule.getCount());
            }
            default ->
                    throw new IllegalArgumentException(
                            "Unknown prerequisite rule: " + rule.getType());
        }
        return json;
    }

    private JsonArray rulesJson(List<PrerequisiteRule> rules) {
        JsonArray json = new JsonArray();
        for (PrerequisiteRule rule : rules) json.add(ruleJson(rule));
        return json;
    }
}
