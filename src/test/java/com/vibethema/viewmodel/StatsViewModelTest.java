package com.vibethema.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vibethema.model.*;
import com.vibethema.model.equipment.Armor;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.Specialty;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.utils.notifications.NotificationObserver;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class StatsViewModelTest {

    private StatsViewModel viewModel;
    private CharacterData data;

    @BeforeEach
    void setUp() {
        data = new CharacterData();
        viewModel = new StatsViewModel(data);
    }

    @Test
    void testJumpToCharmsPublishesMessage() {
        AtomicReference<String> receivedAbility = new AtomicReference<>();

        NotificationObserver observer =
                (name, payload) -> {
                    if (payload != null && payload.length > 0) {
                        receivedAbility.set((String) payload[0]);
                    }
                };

        Messenger.subscribe("jump_to_charms", observer);

        try {
            viewModel.jumpToCharms("Investigation");
            assertEquals("Investigation", receivedAbility.get());
        } finally {
            Messenger.unsubscribe("jump_to_charms", observer);
        }
    }

    @Test
    void testMotePropertiesDelegateToModel() {
        assertEquals(data.personalMotesProperty().get(), viewModel.personalMotesProperty().get());
        assertEquals(
                data.peripheralMotesProperty().get(), viewModel.peripheralMotesProperty().get());

        data.essenceProperty().set(5);
        assertEquals(data.personalMotesProperty().get(), viewModel.personalMotesProperty().get());
        assertEquals(
                data.peripheralMotesProperty().get(), viewModel.peripheralMotesProperty().get());
    }

    @Test
    void testHealthLevelsPropertyDelegatesToModel() {
        assertEquals(data.healthLevelsProperty().size(), viewModel.healthLevelsProperty().size());

        data.getAttribute(com.vibethema.model.traits.Attribute.STAMINA).set(5);
        assertEquals(data.healthLevelsProperty().size(), viewModel.healthLevelsProperty().size());
    }

    @Test
    void testModePropertyDelegatesToModel() {
        assertEquals(data.modeProperty(), viewModel.modeProperty());
        assertEquals(CharacterMode.CREATION, viewModel.modeProperty().get());

        data.modeProperty().set(CharacterMode.EXPERIENCED);
        assertEquals(CharacterMode.EXPERIENCED, viewModel.modeProperty().get());
    }

    @Test
    void testCraftManagement() {
        assertEquals(0, viewModel.getCraftRows().size());

        // Test Add
        viewModel.addCraft("Carpentry");
        assertEquals(1, viewModel.getCraftRows().size());
        assertEquals("Carpentry", viewModel.getCraftRows().get(0).expertiseProperty().get());

        // Test Edit
        com.vibethema.model.traits.CraftAbility model = viewModel.getCraftRows().get(0).getModel();
        viewModel.editCraft(model, "Shipwright");
        assertEquals("Shipwright", viewModel.getCraftRows().get(0).expertiseProperty().get());

        // Test Delete
        viewModel.deleteCraft(model);
        assertEquals(0, viewModel.getCraftRows().size());
    }

    @Test
    void testSpecialtyManagement() {
        assertEquals(0, viewModel.getSpecialtyRows().size());

        // Test Add
        viewModel.addSpecialty("Fast Talk", "Presence");
        assertEquals(1, viewModel.getSpecialtyRows().size());
        assertEquals("Fast Talk", viewModel.getSpecialtyRows().get(0).nameProperty().get());
        assertEquals("Presence", viewModel.getSpecialtyRows().get(0).abilityProperty().get());

        // Test Edit
        com.vibethema.model.traits.Specialty model = viewModel.getSpecialtyRows().get(0).getModel();
        viewModel.editSpecialty(model, "Silver Tongue", "Performance");
        assertEquals("Silver Tongue", viewModel.getSpecialtyRows().get(0).nameProperty().get());
        assertEquals("Performance", viewModel.getSpecialtyRows().get(0).abilityProperty().get());

        // Test Delete
        viewModel.deleteSpecialty(model);
        assertEquals(0, viewModel.getSpecialtyRows().size());
    }

    @Test
    void derivedStatsShowTheAdjustedValueForTheirAbilitySpecialties() {
        data.getAttribute(Attribute.DEXTERITY).set(3);
        data.getAttribute(Attribute.WITS).set(3);
        data.getAttribute(Attribute.MANIPULATION).set(2);
        data.getAbility(Ability.DODGE).set(3);
        data.getAbility(Ability.AWARENESS).set(3);
        data.getAbility(Ability.INTEGRITY).set(3);
        data.getAbility(Ability.SOCIALIZE).set(2);

        assertEquals("Join Battle: 6 dice", viewModel.getJoinBattle().summaryProperty().get());
        viewModel.addSpecialty("Unarmored", Ability.DODGE.getDisplayName());
        viewModel.addSpecialty("Spotting Ambushes", Ability.AWARENESS.getDisplayName());
        viewModel.addSpecialty("Resisting Threats", Ability.INTEGRITY.getDisplayName());
        viewModel.addSpecialty("Hiding Fear", Ability.SOCIALIZE.getDisplayName());

        assertEquals(
                "Evasion: 3 · 4 with Unarmored", viewModel.getEvasion().summaryProperty().get());
        assertEquals(
                "Join Battle: 6 dice · 7 dice with Spotting Ambushes",
                viewModel.getJoinBattle().summaryProperty().get());
        assertEquals(
                "Wits 3 + Awareness 3 = 6 dice\nWith Spotting Ambushes\n"
                        + "Wits 3 + Awareness 3 + 1 = 7 dice",
                viewModel.getJoinBattle().detailsProperty().get());
        assertEquals(
                "Resolve: 3 · 4 with Resisting Threats",
                viewModel.getResolve().summaryProperty().get());
        assertEquals("Guile: 2 · 3 with Hiding Fear", viewModel.getGuile().summaryProperty().get());
    }

    @Test
    void derivedStatDetailsTrackRoundingAndSpecialtyEdits() {
        var evasion = viewModel.getEvasion();
        data.getAttribute(Attribute.DEXTERITY).set(3);
        data.getAbility(Ability.DODGE).set(2);
        Specialty unarmored = new Specialty("Unarmored", Ability.DODGE.getDisplayName());
        Specialty againstArchers = new Specialty("Against Archers", Ability.DODGE.getDisplayName());
        data.getSpecialties().addAll(unarmored, againstArchers);

        assertEquals("Evasion: 3", evasion.summaryProperty().get());
        assertEquals(
                "(Dexterity 3 + Dodge 2) ÷ 2 = 3 (rounded up)\n"
                        + "With Unarmored or Against Archers\n"
                        + "(Dexterity 3 + Dodge 2 + 1) ÷ 2 = 3 (rounded up)",
                evasion.detailsProperty().get());

        data.getAbility(Ability.DODGE).set(3);
        assertEquals(
                "Evasion: 3 · 4 with Unarmored or Against Archers",
                evasion.summaryProperty().get());

        viewModel.editSpecialty(
                againstArchers, "Against Ranged Attacks", Ability.DODGE.getDisplayName());
        assertEquals(
                "Evasion: 3 · 4 with Unarmored or Against Ranged Attacks",
                evasion.summaryProperty().get());
        assertTrue(
                evasion.detailsProperty()
                        .get()
                        .contains("With Unarmored or Against Ranged Attacks"));

        viewModel.editSpecialty(
                againstArchers, "Spotting Ambushes", Ability.AWARENESS.getDisplayName());
        assertEquals("Evasion: 3 · 4 with Unarmored", evasion.summaryProperty().get());

        viewModel.deleteSpecialty(unarmored);
        assertEquals("Evasion: 3", evasion.summaryProperty().get());
        assertEquals(
                "(Dexterity 3 + Dodge 3) ÷ 2 = 3 (rounded up)", evasion.detailsProperty().get());
    }

    @Test
    void evasionTracksEquippedArmorAndItsMobilityPenalty() {
        var evasion = viewModel.getEvasion();
        data.getAttribute(Attribute.DEXTERITY).set(3);
        data.getAbility(Ability.DODGE).set(3);
        data.getSpecialties().add(new Specialty("Against Archers", "Dodge"));
        var medium = new Armor("Mail");
        medium.setWeight(Armor.ArmorWeight.MEDIUM);
        var heavy = new Armor("Plate");
        heavy.setWeight(Armor.ArmorWeight.HEAVY);
        data.getArmors().addAll(medium, heavy);
        assertEquals("Evasion: 3 · 4 with Against Archers", evasion.summaryProperty().get());

        medium.setEquipped(true);
        assertEquals("Evasion: 2 · 3 with Against Archers", evasion.summaryProperty().get());
        assertEquals(
                "(Dexterity 3 + Dodge 3) ÷ 2 (rounded up) − 1 (armor) = 2\n"
                        + "With Against Archers\n"
                        + "(Dexterity 3 + Dodge 3 + 1) ÷ 2 (rounded up) − 1 (armor) = 3",
                evasion.detailsProperty().get());

        heavy.setEquipped(true);
        assertEquals(1, data.evasionProperty().get());
        heavy.setStatOverrides(Map.of(Armor.Stat.MOBILITY_PENALTY, 0));
        assertEquals(3, data.evasionProperty().get());
        medium.setEquipped(true);
        assertEquals(2, data.evasionProperty().get());
        data.getArmors().remove(medium);
        assertEquals(3, data.evasionProperty().get());
    }
}
