package com.vibethema.model.gameplay;

import com.vibethema.model.CharacterData;
import com.vibethema.model.ExaltType;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class DicePoolTraits {
    private static final Map<Attribute, String> ATTRIBUTE_ALIASES =
            Map.of(
                    Attribute.STRENGTH, "str",
                    Attribute.DEXTERITY, "dex",
                    Attribute.STAMINA, "sta",
                    Attribute.CHARISMA, "cha",
                    Attribute.MANIPULATION, "man",
                    Attribute.APPEARANCE, "app",
                    Attribute.PERCEPTION, "per",
                    Attribute.INTELLIGENCE, "int",
                    Attribute.WITS, "wit");

    public record Trait(String name, String alias, String qualifier, int rating, Ability ability) {
        public String expression() {
            if (qualifier.isEmpty()) return name.toLowerCase(Locale.ROOT);
            return qualifier + "(\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\")";
        }

        public String displayName() {
            return switch (qualifier) {
                case "craft" -> name + " (Craft)";
                case "ma" -> name + " (Martial Arts)";
                default -> name;
            };
        }

        boolean matches(String qualifier, String name) {
            return this.qualifier.equalsIgnoreCase(qualifier)
                    && (this.name.equalsIgnoreCase(name)
                            || (!alias.isEmpty() && alias.equalsIgnoreCase(name)));
        }
    }

    private final CharacterData character;
    private final Map<String, Trait> traits = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    public DicePoolTraits(CharacterData character) {
        this.character = character;
        character
                .getAttributes()
                .forEach((attribute, rating) ->
                        add(
                                new Trait(
                                        attribute.getDisplayName(),
                                        ATTRIBUTE_ALIASES.get(attribute),
                                        "",
                                        rating.get(),
                                        null)));
        character
                .getAbilities()
                .forEach((ability, rating) -> {
                    if (ability != Ability.CRAFT && ability != Ability.MARTIAL_ARTS) {
                        add(new Trait(ability.getDisplayName(), "", "", rating.get(), ability));
                    }
                });
        character
                .getCrafts()
                .forEach(craft -> {
                    if (craft.getExpertise() != null && !craft.getExpertise().isBlank()) {
                        add(
                                new Trait(
                                        craft.getExpertise(),
                                        "",
                                        "craft",
                                        craft.getRating(),
                                        Ability.CRAFT));
                    }
                });
        character
                .getMartialArtsStyles()
                .forEach(style -> {
                    if (style.getStyleName() != null && !style.getStyleName().isBlank()) {
                        add(
                                new Trait(
                                        style.getStyleName(),
                                        "",
                                        "ma",
                                        style.getRating(),
                                        Ability.MARTIAL_ARTS));
                    }
                });
    }

    private void add(Trait trait) {
        // Several character entries can have the same name. Use their highest rating.
        traits.merge(
                trait.expression(),
                trait,
                (first, second) -> first.rating() >= second.rating() ? first : second);
    }

    Trait resolve(String qualifier, String name) {
        return traits.values().stream()
                .filter(trait -> trait.matches(qualifier, name))
                .findFirst()
                .orElseThrow(() -> {
                    String reference =
                            qualifier.isEmpty() ? name : qualifier + "(\"" + name + "\")";
                    return new IllegalArgumentException("Unknown trait: " + reference);
                });
    }

    int excellencyBonus(Trait attribute, Trait skill) {
        if (character.exaltTypeProperty().get() != ExaltType.SOLAR) {
            throw new IllegalArgumentException(
                    "Automatic Excellency dice are available for Solars.");
        }
        Ability ability = skill.ability();
        String charmAbility =
                ability == Ability.MARTIAL_ARTS ? skill.name() : ability.getDisplayName();
        if (!character.hasExcellency(ability, skill.rating(), charmAbility)) {
            throw new IllegalArgumentException("No Excellency for " + skill.displayName() + ".");
        }
        return attribute.rating() + skill.rating();
    }

    List<Trait> suggestions(String qualifier, String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        return traits.values().stream()
                .filter(trait ->
                        qualifier.isEmpty() || trait.qualifier().equalsIgnoreCase(qualifier))
                .filter(trait ->
                        trait.name().toLowerCase(Locale.ROOT).startsWith(lowerPrefix)
                                || trait.alias().startsWith(lowerPrefix)
                                || (qualifier.isEmpty()
                                        && trait.qualifier().startsWith(lowerPrefix))
                                || (qualifier.isEmpty()
                                        && trait.qualifier().equals("ma")
                                        && "martial arts".startsWith(lowerPrefix)))
                .sorted(Comparator.comparing(Trait::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
