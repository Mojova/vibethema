package com.vibethema.viewmodel.charms;

import com.vibethema.model.CharacterData;
import com.vibethema.model.logic.CharmPurchaseRules;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.PrerequisiteRule;
import com.vibethema.model.mystic.SolarCharm;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class CharmRequirementsText {
    private CharmRequirementsText() {}

    public static String describe(
            Charm c,
            boolean evocation,
            CharacterData data,
            Function<String, String> resolveCharmName) {
        String prereqStr = describePrerequisites(c.getPrerequisites(), data, resolveCharmName);

        if (CharmPurchaseRules.requiresStorytellerApproval(c)) prereqStr = "Storyteller approval";
        List<String> minimums = new ArrayList<>();
        if (!evocation && !(c instanceof SolarCharm solar && solar.isSpecial())) {
            minimums.add(c.getAbility() + " " + c.getMinAbility());
        }
        if (c instanceof SolarCharm solar) {
            solar.getAdditionalAbilityMinimums()
                    .forEach((name, rating) -> minimums.add(name + " " + rating));
        }
        minimums.add("Essence " + c.getMinEssence());
        String baseReqs = "Mins: " + String.join(", ", minimums) + "\nPrereqs: " + prereqStr;
        if (c instanceof SolarCharm solar && solar.getRepurchaseEssence() != null) {
            baseReqs += "\nRepurchase: Essence " + solar.getRepurchaseEssence();
        }
        if (c.getRulesRevisionSource() != null) {
            baseReqs += "\nRules revised by " + c.getRulesRevisionSource();
        }

        if (c.getImportWarnings() != null && !c.getImportWarnings().isEmpty()) {
            baseReqs = "⚠️ WARNING: Problematic Import\n" + baseReqs;
        }
        return baseReqs;
    }

    private static String describePrerequisites(
            PrerequisiteRule rule, CharacterData data, Function<String, String> resolveCharmName) {
        if (rule == null) return "None";
        return switch (rule.getType()) {
            case "charm" -> resolveCharmName.apply(rule.getCharmId());
            case "allOf" -> joinRules(rule.getRequirements(), " and ", data, resolveCharmName);
            case "anyOf" -> joinRules(rule.getOptions(), " or ", data, resolveCharmName);
            case "countOf" ->
                    "Any "
                            + rule.getCount()
                            + " of: "
                            + rule.getCharmIds().stream()
                                    .map(resolveCharmName)
                                    .collect(Collectors.joining(", "));
            case "countFromAbilities" -> {
                String from =
                        rule.getAbilities() == null ? "" : String.join(", ", rule.getAbilities());
                if (rule.isExcludeExcellencies()) {
                    yield "Other non-Excellency "
                            + from
                            + " Charms: "
                            + rule.getSatisfiedCount(data)
                            + "/"
                            + rule.getCount();
                }
                yield "Any " + rule.getCount() + " Charms from " + from;
            }
            case "countFromSingleAbility" -> "Any " + rule.getCount() + " Charms from one Ability";
            case "bridgeFromOtherAbility" ->
                    "Any " + rule.getRequiredCount(data) + " Charms from one other Ability";
            case "countMatchingPredicate" -> {
                String predicate = rule.getPredicate();
                String casteFavoredPrefix = "abilityIsCasteOrFavored:";
                if (predicate != null && predicate.startsWith(casteFavoredPrefix)) {
                    yield predicate.substring(casteFavoredPrefix.length()) + " as Caste or Favored";
                }
                yield "Any " + rule.getCount() + " Charms that " + predicate;
            }
            default -> "Unrecognized prerequisite";
        };
    }

    private static String joinRules(
            List<PrerequisiteRule> rules,
            String separator,
            CharacterData data,
            Function<String, String> resolveCharmName) {
        if (rules == null || rules.isEmpty()) return "None";
        return rules.stream()
                .map(rule -> describePrerequisites(rule, data, resolveCharmName))
                .collect(Collectors.joining(separator));
    }
}
