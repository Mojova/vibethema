package com.vibethema.model;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.vibethema.model.equipment.Armor;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.Spell;
import com.vibethema.model.social.Intimacy;
import com.vibethema.model.traits.Merit;
import java.util.List;
import org.junit.jupiter.api.Test;

class SourceMetadataPersistenceTest {
    @Test
    void preservesSourceIdsForMeritsAndSpells() {
        CharacterData data = new CharacterData();
        Merit merit = new Merit("instance", "definition", "Artifact", 3);
        merit.setSourceId("exalted-3e-core");
        data.getMerits().clear();
        data.getMerits().add(merit);

        Spell spell =
                new Spell("spell-id", "Fire", "TERRESTRIAL", "5m", List.of(), "Instant", "text");
        spell.setSourceId("exalted-3e-core");
        data.getSpells().add(spell);

        CharacterSaveState state = data.exportState();

        assertEquals("exalted-3e-core", state.merits.get(0).sourceId);
        assertEquals("exalted-3e-core", state.spells.get(0).sourceId);

        CharacterData restored = new CharacterData();
        restored.importState(state, new com.vibethema.service.EquipmentDataService());
        assertEquals("exalted-3e-core", restored.getMerits().get(0).getSourceId());
        assertEquals("exalted-3e-core", restored.getSpells().get(0).getSourceId());
    }

    @Test
    void persistsPolarityAndSelectedControlSpellById() {
        CharacterData data = new CharacterData();
        var intimacy =
                new Intimacy(
                        "1",
                        "Oppose tyranny",
                        Intimacy.Type.PRINCIPLE,
                        Intimacy.Intensity.DEFINING);
        intimacy.setPolarity(Intimacy.Polarity.NEGATIVE);
        data.getIntimacies().add(intimacy);

        data.addCharm(
                new PurchasedCharm("sorcery", SystemData.TERRESTRIAL_CIRCLE_SORCERY, "Occult"));
        var flight = new Spell("Flight", Spell.Circle.TERRESTRIAL);
        var flame = new Spell("Flame", Spell.Circle.TERRESTRIAL);
        data.getSpells().addAll(flight, flame);
        data.setControlSpell(flame);

        var gson = new Gson();
        var state = gson.fromJson(gson.toJson(data.exportState()), CharacterSaveState.class);
        var restored = new CharacterData();
        restored.importState(state, null);
        assertEquals(Intimacy.Polarity.NEGATIVE, restored.getIntimacies().getFirst().getPolarity());
        assertTrue(restored.isControlSpell(restored.getSpells().getLast()));

        state.controlSpells = null;
        state.intimacies.getFirst().polarity = null;
        restored.importState(state, null);
        assertEquals(
                Intimacy.Polarity.UNSPECIFIED, restored.getIntimacies().getFirst().getPolarity());
        assertTrue(restored.isControlSpell(restored.getSpells().getFirst()));
    }

    @Test
    void legacyNamedArtifactRatingSurvivesDescriptionEditsAndReloading() {
        var item = new Armor.ArmorData();
        item.name = "Artifact armour";
        item.sourceId = "exalted-3e-core";
        item.type = Armor.ArmorType.ARTIFACT;
        item.weight = Armor.ArmorWeight.MEDIUM;
        item.description = "Orichalcum Lamellar Armor, Artifact 5\n\nDescription";
        var armor = Armor.fromData(item);
        armor.setDescription("Character's notes");
        var data = new CharacterData();
        data.getArmors().add(armor.copy());
        var restored = new CharacterData();
        restored.importState(data.exportState(), null);
        assertEquals(5, restored.getArmors().getFirst().getArtifactRating());
        assertEquals("Character's notes", restored.getArmors().getFirst().getDescription());
    }
}
