package com.vibethema.model.logic;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.vibethema.model.*;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.Spell;
import com.vibethema.model.progression.*;
import com.vibethema.model.traits.*;
import com.vibethema.viewmodel.experience.ExperienceViewModel;
import com.vibethema.viewmodel.footer.FooterViewModel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ExperienceRuleEngineTest {
    private static final Logger logger = LoggerFactory.getLogger(ExperienceRuleEngineTest.class);

    private CharacterData data;
    private CharacterSaveState snapshot;

    @BeforeEach
    void setUp() {
        data = new CharacterData();
        snapshot = new CharacterSaveState();

        // Initialize basic snapshot structure to prevent NPEs
        snapshot.attributes = new java.util.HashMap<>();
        snapshot.abilities = new java.util.HashMap<>();
        snapshot.merits = new java.util.ArrayList<>();
        snapshot.crafts = new java.util.ArrayList<>();
        snapshot.martialArts = new java.util.ArrayList<>();
        snapshot.specialties = new java.util.ArrayList<>();
        snapshot.unlockedCharms = new java.util.ArrayList<>();
        snapshot.spells = new java.util.ArrayList<>();
        snapshot.willpower = 5;
    }

    @Test
    void testNoSnapshotReturnsEmptyStatus() {
        data.getXpAwards().add(new XpAward("Init", 10, false));
        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, null);

        assertEquals(10, status.totalRegularXpAwarded);
        assertEquals(0, status.regularXpSpent);
        assertTrue(status.log.isEmpty());
    }

    @Test
    void testAttributeCost() {
        snapshot.attributes.put(Attribute.STRENGTH.name(), 2);
        data.getAttribute(Attribute.STRENGTH).set(4);

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // 2 -> 3 (cost 8), 3 -> 4 (cost 12) = Total 20
        for (ExperiencePurchase p : status.log) {
            logger.info("PURCHASE: {} : {}", p.getDescription(), p.getCost());
        }
        assertEquals(20, status.regularXpSpent);
        assertEquals(2, status.log.size());
    }

    @Test
    void testFavoredAbilityCost() {
        snapshot.abilities.put(Ability.AWARENESS.name(), 1);
        data.getAbility(Ability.AWARENESS).set(3);
        data.getFavoredAbility(Ability.AWARENESS).set(true);

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // 1 -> 2 (cost 1*2 - 1 = 1), 2 -> 3 (cost 2*2 - 1 = 3) = Total 4
        assertEquals(4, status.regularXpSpent);
    }

    @Test
    void testNonFavoredAbilityCost() {
        snapshot.abilities.put(Ability.STEALTH.name(), 2);
        data.getAbility(Ability.STEALTH).set(4);
        data.getFavoredAbility(Ability.STEALTH).set(false);
        data.getCasteAbility(Ability.STEALTH).set(false);

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // 2 -> 3 (cost 4), 3 -> 4 (cost 6) = Total 10
        assertEquals(10, status.regularXpSpent);
    }

    @Test
    void testNewAbilityCost() {
        // Not in snapshot (so 0), data is 1
        data.getAbility(Ability.LARCENY).set(1);

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // New ability costs 3
        assertEquals(3, status.regularXpSpent);
    }

    @Test
    void testMeritCost() {
        CharacterSaveState.MeritData md = new CharacterSaveState.MeritData();
        md.name = "Resources";
        md.rating = 2;
        snapshot.merits.add(md);
        data.getMerits().add(new Merit("res1", "Resources", 4));

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // 2 -> 3 (cost 9), 3 -> 4 (cost 12) = Total 21
        assertEquals(21, status.regularXpSpent);
    }

    @Test
    void testSolarCharmCostAndTypeRouting() {
        // Solar charm (ability matches core enum)
        data.getUnlockedCharms()
                .add(new PurchasedCharm("charm1", "Dipping Swallow Defense", "Melee"));
        data.getFavoredAbility(Ability.MELEE).set(true); // Favored -> 8

        data.getUnlockedCharms()
                .add(
                        new PurchasedCharm(
                                "charm2",
                                "Peony Blade",
                                "Melee")); // Non-favored would be 10, but since Melee is favored
        // it's 8.

        data.getUnlockedCharms().add(new PurchasedCharm("charm3", "Some Archery Charm", "Archery"));
        data.getFavoredAbility(Ability.ARCHERY).set(false); // Non-favored -> 10

        // Give them 100 regular and 100 solar XP
        data.getXpAwards().add(new XpAward("Reg", 100, false));
        data.getXpAwards().add(new XpAward("Sol", 100, true));

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // Charms belong to core abilities, so they are solar charms and CANNOT use Solar XP!
        // Total cost: 8 + 8 + 10 = 26
        assertEquals(26, status.regularXpSpent);
        assertEquals(0, status.solarXpSpent); // None could use solar xp
        assertEquals(3, status.log.size());
    }

    @Test
    void testMartialArtsAndEvocationSolarXpRouting() {
        // Evocation
        data.getUnlockedCharms()
                .add(new PurchasedCharm("charm1", "Volcano Cutter", "Evocation")); // Cost 10

        // MA Charm
        data.getMartialArtsStyles().add(new MartialArtsStyle("id", "Snake Style", 1));
        data.getMartialArtsStyles().get(0).setCaste(true);
        data.getUnlockedCharms()
                .add(
                        new PurchasedCharm(
                                "charm2",
                                "Striking Cobra Technique",
                                "Snake Style")); // Favored -> Cost 8

        // Give 15 Solar XP. Costs are 21.
        data.getXpAwards().add(new XpAward("Sol", 15, true));

        ExperienceRuleEngine.ExperienceStatus status =
                ExperienceRuleEngine.calculateStatus(data, snapshot);

        // Total cost 21. They can all use Solar XP.
        // 15 is eaten by Solar pool, remaining 6 spills over to Regular pool.
        assertEquals(15, status.solarXpSpent);
        assertEquals(6, status.regularXpSpent);
    }

    @Test
    void aNewCircleGrantsOneFreeControlSpellAndDoesNotRepeatTheCreationGrant() {
        var terrestrial = new Spell("Flight", Spell.Circle.TERRESTRIAL);
        data.addCharm(
                new PurchasedCharm("terrestrial", SystemData.TERRESTRIAL_CIRCLE_SORCERY, "Occult"));
        data.getSpells().add(terrestrial);
        data.setControlSpell(terrestrial);
        snapshot = data.exportState();

        var celestial = new Spell("Doom", Spell.Circle.CELESTIAL);
        var extra = new Spell("Flame", Spell.Circle.TERRESTRIAL);
        data.addCharm(
                new PurchasedCharm("celestial", SystemData.CELESTIAL_CIRCLE_SORCERY, "Occult"));
        data.getSpells().addAll(celestial, extra);
        data.setControlSpell(celestial);
        data.setControlSpell(extra);

        var spellPurchases =
                ExperienceRuleEngine.calculateStatus(data, snapshot).log.stream()
                        .filter(purchase -> purchase.getDescription().startsWith("Spell: "))
                        .map(ExperiencePurchase::getDescription)
                        .toList();
        assertEquals(java.util.List.of("Spell: Flame"), spellPurchases);
    }

    @Test
    void chargesEachRepeatOfACharmAboveTheCreationCount() {
        var oxBody = new PurchasedCharm("ox-body", "Ox-Body Technique", "Resistance");
        data.addCharm(oxBody);
        finalizeBaseline();
        data.getXpAwards().add(new XpAward("Session", 20, true));

        data.addCharm(oxBody);
        data.addCharm(oxBody);
        assertEquals(20, data.getExperienceStatus().regularXpSpent);
        assertEquals(0, data.getExperienceStatus().solarXpSpent);
        data.removeOneCharm(oxBody.id());
        assertEquals(10, data.getExperienceStatus().regularXpSpent);
    }

    @Test
    void chargesOnlyPublishedPurchasedMeritRatingsAndTracksSeparateInstances() {
        var endurance = new MeritReference();
        endurance.setCategory("Purchased");
        endurance.setRatings(List.of(2, 4));
        var artifact = new MeritReference();
        artifact.setCategory("Story");
        var innate = new MeritReference();
        innate.setCategory("Innate");
        var definitions = Map.of("endurance", endurance, "artifact", artifact, "innate", innate);
        data.setExperienceMeritLookup(definitions::get);
        var original = new Merit("original", "endurance", "Boundless Endurance", 2);
        data.getMerits().add(original);
        finalizeBaseline();

        data.getMerits()
                .addAll(
                        new Merit("new", "endurance", "Boundless Endurance", 2),
                        new Merit("relic", "artifact", "Artifact", 3),
                        new Merit("gift", "innate", "Innate Merit", 2));
        assertEquals(6, data.getExperienceStatus().regularXpSpent);
        original.setName("Renamed Endurance");
        original.setRating(4);
        assertEquals(18, data.getExperienceStatus().regularXpSpent);
        assertEquals(2, data.getExperienceStatus().log.size());
    }

    @Test
    void replacesCreationSpecialtyAndRefreshesTheTabAndFooterFromTheSameStatus() {
        data.getAbility(Ability.LORE).set(1);
        data.getSpecialties().add(new Specialty("original", "History", "Lore"));
        finalizeBaseline();
        var experience = new ExperienceViewModel(data);
        var footer = new FooterViewModel(data, () -> {});

        data.getSpecialties().set(0, new Specialty("replacement", "Geography", "Lore"));
        assertEquals(3, experience.getExperienceStatus().regularXpSpent);
        assertEquals("Regular XP: 3/0", footer.regularXpTextProperty().get());
        assertTrue(
                experience
                        .getExperienceStatus()
                        .log
                        .getFirst()
                        .getDescription()
                        .contains("Geography"));
        data.getAttribute(Attribute.STRENGTH).set(2);
        assertEquals(2, experience.getExperienceStatus().log.size());
        assertEquals("Regular XP: 7/0", footer.regularXpTextProperty().get());
    }

    @Test
    void keepsPoolAssignmentsThroughNewAwardsSaveAndRestore() {
        finalizeBaseline();
        var experience = new ExperienceViewModel(data);
        experience.addAward("First session", 2, true);
        data.getAttribute(Attribute.STRENGTH).set(2);
        experience.addAward("Second session", 20, true);
        assertEquals(2, data.getExperienceStatus().regularXpSpent);
        assertEquals(2, data.getExperienceStatus().solarXpSpent);

        data.getAttribute(Attribute.DEXTERITY).set(2);
        assertTrue(experience.addExpenditure("Sorcerous working", 5, true));
        assertFalse(experience.addExpenditure("Invalid", 0, false));
        assertEquals(11, data.getExperienceStatus().solarXpSpent);

        var gson = new Gson();
        var saved = gson.fromJson(gson.toJson(data.exportState()), CharacterSaveState.class);
        var reopened = new CharacterData();
        reopened.importState(saved, null);
        assertEquals(2, reopened.getExperienceStatus().regularXpSpent);
        assertEquals(11, reopened.getExperienceStatus().solarXpSpent);
        assertEquals("Sorcerous working", reopened.getXpExpenditures().getFirst().description());
        var reopenedExperience = new ExperienceViewModel(reopened);
        reopenedExperience.removeExpenditure(reopened.getXpExpenditures().getFirst());
        assertEquals(6, reopened.getExperienceStatus().solarXpSpent);
        reopened.restoreState(saved, null);
        assertEquals(11, reopenedExperience.getExperienceStatus().solarXpSpent);
    }

    private void finalizeBaseline() {
        data.setCreationSnapshot(data.exportState());
        data.setMode(CharacterMode.EXPERIENCED);
    }
}
