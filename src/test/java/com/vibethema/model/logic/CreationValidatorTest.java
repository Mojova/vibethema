package com.vibethema.model.logic;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.model.*;
import com.vibethema.model.equipment.OtherEquipment;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.mystic.*;
import com.vibethema.model.social.Intimacy;
import com.vibethema.model.traits.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class CreationValidatorTest {
    private boolean has(CharacterData data, String code) {
        return CreationValidator.validate(data).issues().stream()
                .anyMatch(i -> i.code().equals(code));
    }

    @Test
    void acceptsCompleteCharacterWithoutMutatingIt() {
        CharacterData data = CreationTestCharacters.ready();
        CharacterSaveState before = data.exportState();
        assertTrue(
                CreationValidator.validate(data).isReady(),
                CreationValidator.validate(data).describe());
        assertEquals(before, data.exportState());
        assertFalse(data.isDirty());
        assertThrows(
                UnsupportedOperationException.class,
                () -> CreationValidator.validate(data).issues().clear());
    }

    @Test
    void reportsMissingChoicesAndPoolsIndividually() {
        CharacterData data = new CharacterData();
        for (String code :
                List.of(
                        "caste",
                        "supernal",
                        "attribute_priorities",
                        "ability_pool",
                        "specialty_pool",
                        "charm_pool",
                        "bonus_points",
                        "limit_trigger",
                        "intimacies",
                        "defining_intimacy",
                        "major_intimacy",
                        "positive_intimacy",
                        "negative_intimacy")) assertTrue(has(data, code), code);
    }

    @Test
    void experiencedSolarProfileUsesItsOwnBudgetAndSurvivesReopening() {
        CharacterData data = CreationTestCharacters.ready();
        data.creationProfileProperty().set(CreationProfile.EXPERIENCED_SOLAR);
        assertEquals(2, data.essenceProperty().get());
        assertEquals(12, CreationRuleEngine.calculateStatus(data).bonusPointsSpent);
        assertTrue(has(data, "charm_pool"));
        data.willpowerProperty().set(8);
        for (int i = 0; i < 5; i++) {
            data.addCharm(new PurchasedCharm("advanced-" + i, "Advanced Charm " + i, "Melee"));
        }
        assertTrue(
                CreationValidator.validate(data).isReady(),
                CreationValidator.validate(data).describe());

        var reopened = new CharacterData();
        reopened.importState(data.exportState(), null);
        assertEquals(CreationProfile.EXPERIENCED_SOLAR, reopened.getCreationProfile());
        assertTrue(CreationValidator.validate(reopened).isReady());
        reopened.clear();
        assertEquals(CreationProfile.STANDARD_SOLAR, reopened.getCreationProfile());
        assertEquals(1, reopened.essenceProperty().get());
    }

    @Test
    void cannotCompensateForUnderfilledAttributeCategoryWithBonusDotsElsewhere() {
        CharacterData data = CreationTestCharacters.ready();
        data.getAttribute(Attribute.STRENGTH).set(5);
        data.getAttribute(Attribute.WITS).set(1);
        assertEquals(18, CreationRuleEngine.calculateStatus(data).attributesSpent);
        assertTrue(has(data, "attribute_pool"));
    }

    @Test
    void dotsAboveThreeDoNotFillFreeAbilityPool() {
        CharacterData data = CreationTestCharacters.ready();
        data.getAbilities().values().forEach(p -> p.set(0));
        for (Ability ability :
                List.of(
                        Ability.ARCHERY,
                        Ability.ATHLETICS,
                        Ability.AWARENESS,
                        Ability.BRAWL,
                        Ability.BUREAUCRACY)) data.getAbility(ability).set(5);
        data.getAbility(Ability.DODGE).set(3);
        assertEquals(28, CreationRuleEngine.calculateStatus(data).abilitiesSpent);
        assertTrue(has(data, "ability_pool"));
    }

    @Test
    void checksFavoredRatingsAndCasteMembership() {
        CharacterData data = CreationTestCharacters.ready();
        data.getAbility(Ability.OCCULT).set(0);
        assertTrue(has(data, "favored_rating"));
        data.getCasteAbility(Ability.SAIL).set(true);
        assertTrue(has(data, "caste_ability"));
    }

    @Test
    void favoredCraftAndBrawlUseTheirSpecializedRatings() {
        CharacterData data = CreationTestCharacters.ready();
        data.getFavoredAbility(Ability.CRAFT).set(true);
        data.getCrafts().add(new CraftAbility("Smithing", 1));
        data.getFavoredAbility(Ability.BRAWL).set(true);
        data.getAbility(Ability.BRAWL).set(0);
        data.getMartialArtsStyles().add(new MartialArtsStyle(null, "Test Style", 1));
        assertFalse(has(data, "favored_rating"));
    }

    @Test
    void blankIntimaciesDoNotCountAndIntensitiesAreRequired() {
        CharacterData data = CreationTestCharacters.ready();
        data.getIntimacies().getFirst().setName(" ");
        assertTrue(has(data, "intimacies"));
        assertTrue(has(data, "defining_intimacy"));
        data.getIntimacies().get(1).setIntensity(Intimacy.Intensity.MINOR);
        assertTrue(has(data, "major_intimacy"));
    }

    @Test
    void checksRatingBoundsAndCreationMode() {
        CharacterData data = CreationTestCharacters.ready();
        data.getAttribute(Attribute.STRENGTH).set(6);
        assertTrue(has(data, "rating"));
        data.setMode(CharacterMode.EXPERIENCED);
        assertTrue(has(data, "mode"));
    }

    @Test
    void rechecksLostCharmPrerequisitesAndMissingDefinitions() {
        CharacterData data = CreationTestCharacters.ready();
        List<Charm> definitions = CreationTestCharacters.definitions();
        Map<String, Charm> catalog = new HashMap<>();
        definitions.forEach(c -> catalog.put(c.getId(), c));
        assertTrue(CreationValidator.validate(data, catalog::get).isReady());
        definitions.get(1).setPrerequisites(PrerequisiteRule.charm(definitions.getFirst().getId()));
        data.removeCharm(definitions.getFirst().getId());
        assertTrue(
                CreationValidator.validate(data, catalog::get).issues().stream()
                        .anyMatch(i -> i.code().equals("charm_requirements")));
        catalog.remove(definitions.get(2).getId());
        assertTrue(
                CreationValidator.validate(data, catalog::get).issues().stream()
                        .anyMatch(i -> i.code().equals("charm_definition")));
    }

    @Test
    void checksSpellCircleAfterSorceryIsRefunded() {
        CharacterData data = CreationTestCharacters.ready();
        data.getSpells().add(new Spell("Test Spell", Spell.Circle.CELESTIAL));
        assertTrue(has(data, "sorcery"));
        assertTrue(has(data, "spell_circle"));
    }

    @Test
    void excessiveStackablePurchasesAreRejected() {
        CharacterData data = CreationTestCharacters.ready();
        var definitions = CreationTestCharacters.definitions();
        var charm = definitions.getFirst();
        charm.setName("Ox-Body Technique");
        charm.setKeywords(List.of("Stackable"));
        data.getAbility(Ability.RESISTANCE).set(1);
        data.addCharm(new PurchasedCharm(charm.getId(), charm.getName(), charm.getAbility()));
        var catalog = new HashMap<String, Charm>();
        definitions.forEach(c -> catalog.put(c.getId(), c));
        assertTrue(
                CreationValidator.validate(data, catalog::get).issues().stream()
                        .anyMatch(i -> i.code().equals("charm_limit")));
    }

    @Test
    void blankAndOutOfRangeCustomMeritsAreRejected() {
        CharacterData data = CreationTestCharacters.ready();
        data.getMerits().clear();
        data.getMerits().add(new Merit("blank", " ", 10));
        var result = CreationValidator.validate(data);
        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("merit_name")));
        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("merit_rating")));
        var issue =
                result.issues().stream()
                        .filter(i -> i.code().equals("merit_name"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(new CreationValidator.Location("Merits", "merit_blank"), issue.location());
    }

    @Test
    void catalogRatingsIncludeZeroAndRejectUnsupportedValuesAndMissingDefinitions() {
        CharacterData data = CreationTestCharacters.ready();
        MeritReference definition = new MeritReference();
        definition.setId("defined");
        definition.setName("Test defined Merit");
        definition.setRatings(List.of(0, 2, 4));
        Merit merit = new Merit("test", definition.getId(), definition.getName(), 3);
        data.getMerits().add(merit);
        var result =
                CreationValidator.validate(
                        data,
                        id ->
                                CreationTestCharacters.definitions().stream()
                                        .filter(c -> c.getId().equals(id))
                                        .findFirst()
                                        .orElse(null),
                        id -> definition);
        assertTrue(result.issues().stream().anyMatch(i -> i.code().equals("merit_rating")));
        merit.setRating(0);
        assertTrue(
                CreationValidator.validate(
                                data,
                                id ->
                                        CreationTestCharacters.definitions().stream()
                                                .filter(c -> c.getId().equals(id))
                                                .findFirst()
                                                .orElse(null),
                                id -> definition)
                        .isReady());
        assertTrue(
                CreationValidator.validate(data, id -> null, id -> null).issues().stream()
                        .anyMatch(i -> i.code().equals("merit_definition")));
    }

    @Test
    void refundingMartialArtistInvalidatesExistingStylesAndCharms() {
        CharacterData data = CreationTestCharacters.ready();
        data.getMartialArtsStyles().add(new MartialArtsStyle("test", "Test Style", 1));
        assertTrue(has(data, "martial_artist"));
        Merit merit =
                new Merit("artist", MeritRules.MARTIAL_ARTIST_ID, "Renamed Martial Artist", 4);
        data.getMerits().add(merit);
        assertFalse(has(data, "martial_artist"));
        MartialArtsCharm charm = new MartialArtsCharm();
        charm.setName("Test Martial Charm");
        charm.setAbility("Test Style");
        charm.setMinAbility(1);
        assertTrue(CharmPurchaseRules.canPurchase(charm, data));
        data.getMerits().remove(merit);
        assertTrue(has(data, "martial_artist"));
        assertFalse(CharmPurchaseRules.canPurchase(charm, data));
        data.addCharm(new PurchasedCharm(charm.getId(), charm.getName(), charm.getAbility()));
        assertTrue(
                CreationValidator.validate(data, id -> id.equals(charm.getId()) ? charm : null)
                        .issues()
                        .stream()
                        .anyMatch(i -> i.code().equals("charm_requirements")));
    }

    @Test
    void acceptsLegacyMartialArtistIdentityButNotItsNameAlone() {
        CharacterData data = new CharacterData();
        data.getMerits().add(new Merit("custom", "Martial Artist", 4));
        assertFalse(MeritRules.hasMartialArtist(data));
        data.getMerits()
                .add(
                        new Merit(
                                "legacy",
                                java.util
                                        .UUID
                                        .nameUUIDFromBytes(
                                                "Martial Artist"
                                                        .getBytes(
                                                                java.nio.charset.StandardCharsets
                                                                        .UTF_8))
                                        .toString(),
                                "Martial Artist",
                                4));
        assertFalse(MeritRules.hasMartialArtist(data));
        assertTrue(has(data, "merit_prerequisite"));
        data.getAbility(Ability.BRAWL).set(1);
        assertTrue(MeritRules.hasMartialArtist(data));
        data.getMerits().getLast().setRating(3);
        assertFalse(MeritRules.hasMartialArtist(data));
    }

    @Test
    void acceptsSpendingFewerThanTenFreeMeritDots() {
        CharacterData data = CreationTestCharacters.ready();
        data.getMerits().clear();
        data.willpowerProperty().set(10);
        data.getAbility(Ability.ARCHERY).set(5);
        data.getAbility(Ability.BRAWL).set(5);
        data.getSpecialties().add(new Specialty("Craftsmanship appraisal", "Melee"));
        assertTrue(
                CreationValidator.validate(data).isReady(),
                CreationValidator.validate(data).describe());

        CharacterData restored = new CharacterData();
        restored.importState(data.exportState(), null);
        assertTrue(restored.getMerits().isEmpty());
        assertTrue(CreationValidator.validate(restored).isReady());
    }

    @Test
    void unratedSpecialtyDoesNotCountAndBecomesValidAfterRatingIsRaised() {
        CharacterData data = CreationTestCharacters.ready();
        var specialty = data.getSpecialties().getFirst();
        specialty.setAbility("Sail");
        assertEquals(0, data.getAbility(Ability.SAIL).get());
        assertTrue(has(data, "specialty_ability"));
        assertEquals(3, CreationRuleEngine.calculateStatus(data).specialtiesSpent);
        data.getAbility(Ability.SAIL).set(1);
        assertFalse(has(data, "specialty_ability"));
        assertEquals(4, CreationRuleEngine.calculateStatus(data).specialtiesSpent);
    }

    @Test
    void namedIntimaciesMustIncludeBothPolarities() {
        CharacterData data = CreationTestCharacters.ready();
        data.getIntimacies().getFirst().setPolarity(Intimacy.Polarity.UNSPECIFIED);
        assertTrue(has(data, "positive_intimacy"));
        assertFalse(has(data, "negative_intimacy"));
        data.getIntimacies().getFirst().setPolarity(Intimacy.Polarity.POSITIVE);
        assertTrue(CreationValidator.validate(data).isReady());
    }

    @Test
    void checksAlternativeMeritPrerequisitesFromTheCatalog() {
        CharacterData data = CreationTestCharacters.ready();
        var catalog = new HashMap<String, Charm>();
        CreationTestCharacters.definitions().forEach(charm -> catalog.put(charm.getId(), charm));
        var definition = new MeritReference();
        definition.setId("boundless");
        definition.setRatings(List.of(2));
        definition.setPrerequisites("Stamina or Resistance •••");
        var merits = Map.of(definition.getId(), definition);
        data.getMerits().add(new Merit("new", definition.getId(), "Boundless Endurance", 2));
        data.getAttribute(Attribute.STAMINA).set(2);
        data.getAbility(Ability.RESISTANCE).set(2);
        assertTrue(
                CreationValidator.validate(data, catalog::get, merits::get).issues().stream()
                        .anyMatch(i -> i.code().equals("merit_prerequisite")));
        data.getAbility(Ability.RESISTANCE).set(3);
        assertFalse(
                CreationValidator.validate(data, catalog::get, merits::get).issues().stream()
                        .anyMatch(i -> i.code().equals("merit_prerequisite")));
    }

    @Test
    void initiatingSorceryRequiresARitualAndAnExplicitTerrestrialControlSpell() {
        CharacterData data = CreationTestCharacters.ready();
        data.getUnlockedCharms().removeLast();
        data.addCharm(
                new PurchasedCharm("sorcery", SystemData.TERRESTRIAL_CIRCLE_SORCERY, "Occult"));
        assertTrue(has(data, "shaping_ritual"));
        assertTrue(has(data, "control_spell"));

        var ritual = new ShapingRitual("", "");
        data.getShapingRituals().add(ritual);
        assertTrue(has(data, "shaping_ritual"));
        ritual.setName("Pact with a spirit");

        var spell = new Spell("Flight", Spell.Circle.TERRESTRIAL);
        data.getSpells().add(spell);
        assertTrue(has(data, "control_spell"));
        data.setControlSpell(spell);
        assertTrue(
                CreationValidator.validate(data).isReady(),
                CreationValidator.validate(data).describe());

        data.getSpells().remove(spell);
        assertTrue(data.getControlSpells().isEmpty());
        assertTrue(has(data, "control_spell"));
    }

    @Test
    void eachArtifactRequiresItsOwnMeritWithEnoughDots() {
        CharacterData data = new CharacterData();
        var template = new Weapon.WeaponData();
        template.name = "Named blade";
        template.type = Weapon.WeaponType.ARTIFACT;
        template.range = Weapon.WeaponRange.CLOSE;
        template.category = Weapon.WeaponCategory.MEDIUM;
        template.artifactRating = 4;
        data.getWeapons().add(Weapon.fromData(template));
        var minor = new OtherEquipment("Minor wonder", "");
        minor.setArtifact(true);
        data.getOtherEquipment().add(minor);

        var firstMerit = new Merit("first", MeritRules.ARTIFACT_ID, "Artifact", 3);
        data.getMerits().add(firstMerit);
        var issues =
                CreationValidator.validate(data).issues().stream()
                        .filter(issue -> issue.code().equals("artifact_merit"))
                        .toList();
        assertEquals(1, issues.size());
        assertTrue(issues.getFirst().message().contains("Named blade"));

        firstMerit.setRating(4);
        assertTrue(has(data, "artifact_merit"));
        data.getMerits().add(new Merit("second", MeritRules.ARTIFACT_ID, "Artifact", 2));
        assertFalse(has(data, "artifact_merit"));
    }
}
