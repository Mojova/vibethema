package com.vibethema.model.logic;

import com.vibethema.model.CharacterData;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.CraftAbility;
import com.vibethema.model.traits.MartialArtsStyle;
import com.vibethema.model.traits.Merit;
import com.vibethema.service.DefinitionId;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Pattern;

/** Identity and trait requirements for Core Book Merits. */
public final class MeritRules {
    public static final String MARTIAL_ARTIST_ID =
            DefinitionId.forMerit("exalted-3e-core", "Martial Artist");
    public static final String ARTIFACT_ID = DefinitionId.forMerit("exalted-3e-core", "Artifact");
    private static final String LEGACY_MARTIAL_ARTIST_ID = legacyId("Martial Artist");
    private static final String LEGACY_ARTIFACT_ID = legacyId("Artifact");
    private static final Pattern TRAIT_PREREQUISITE = Pattern.compile("^(.+?)\\s+(•{1,5})$");
    private static final Pattern ALTERNATIVE = Pattern.compile(",\\s*(?:or\\s+)?|\\s+or\\s+");

    private MeritRules() {}

    public static boolean hasMartialArtist(CharacterData data) {
        return data.getAbility(Ability.BRAWL).get() >= 1
                && data.getMerits().stream()
                        .anyMatch(m -> isMartialArtist(m) && m.getRating() == 4);
    }

    static boolean isMartialArtist(Merit merit) {
        return matchesDefinition(merit, MARTIAL_ARTIST_ID, LEGACY_MARTIAL_ARTIST_ID);
    }

    static boolean isArtifact(Merit merit) {
        return matchesDefinition(merit, ARTIFACT_ID, LEGACY_ARTIFACT_ID);
    }

    private static boolean matchesDefinition(Merit merit, String id, String legacyId) {
        return id.equals(merit.getDefinitionId()) || legacyId.equals(merit.getDefinitionId());
    }

    private static String legacyId(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static int abilityRating(CharacterData data, String name) {
        Ability ability = Ability.fromString(name);
        if (ability == Ability.CRAFT)
            return data.getCrafts().stream().mapToInt(CraftAbility::getRating).max().orElse(0);
        if (ability == Ability.MARTIAL_ARTS)
            return data.getMartialArtsStyles().stream()
                    .mapToInt(MartialArtsStyle::getRating)
                    .max()
                    .orElse(0);
        return data.getAbilityRatingByName(name);
    }

    /** Core prerequisites with a shared minimum and one or more alternative rated traits. */
    static boolean meetsTraitPrerequisite(CharacterData data, String prerequisite) {
        if (prerequisite == null) return true;
        var match = TRAIT_PREREQUISITE.matcher(prerequisite.strip());
        if (!match.matches()) return true;
        var traits = Arrays.stream(ALTERNATIVE.split(match.group(1))).map(String::strip).toList();
        if (traits.stream()
                .anyMatch(t -> Ability.fromString(t) == null && Attribute.fromString(t) == null)) {
            return true; // Prerequisites expressed in prose require Storyteller judgement.
        }
        int minimum = match.group(2).length();
        return traits.stream()
                .anyMatch(trait -> {
                    Attribute attribute = Attribute.fromString(trait);
                    return (attribute == null
                                    ? abilityRating(data, trait)
                                    : data.getAttribute(attribute).get())
                            >= minimum;
                });
    }
}
