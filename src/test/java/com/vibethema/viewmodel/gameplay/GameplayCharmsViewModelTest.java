package com.vibethema.viewmodel.gameplay;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.model.CharacterData;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.Evocation;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.SolarCharm;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GameplayCharmsViewModelTest {
    @Test
    void totalsFixedCostsOncePerOwnedCharmAndKeepsVariableCostsVisible() {
        var character = new CharacterData();
        var first = charm("First", "5m, 1wp, 2i");
        var second = charm("Second", "2m + 1 wp, 3a, 1lhl");
        var variable = charm("Variable", "3m or 6m, 1wp");
        var scaling = charm("Scaling", "4m + 1m per die");
        var upgrade = charm("Upgrade", "—(1m, 1wp)");
        var passive = charm("Passive", "—");
        var missing = new PurchasedCharm("missing", "Missing Charm", "Melee");
        var definitions = new HashMap<String, Charm>();
        for (var charm : List.of(first, second, variable, scaling, upgrade, passive)) {
            definitions.put(charm.getId(), charm);
            character.addCharm(purchase(charm));
        }
        character.addCharm(purchase(first));
        character.addCharm(missing);
        character.setDirty(false);
        var viewModel = new GameplayCharmsViewModel(character, definitions::get);

        assertEquals(7, viewModel.ownedCharms().size());
        row(viewModel, "Passive").includedProperty().set(true);
        assertEquals("Combined cost: 0", viewModel.totalTextProperty().get());
        row(viewModel, "First").includedProperty().set(true);
        row(viewModel, "Second").includedProperty().set(true);
        assertEquals("Combined cost: 7m, 2wp, 2i, 3a, 1lhl", viewModel.totalTextProperty().get());

        for (var name : List.of("Variable", "Scaling", "Upgrade", "Missing Charm")) {
            row(viewModel, name).includedProperty().set(true);
        }
        String combined = viewModel.totalTextProperty().get();
        assertTrue(combined.startsWith("Fixed subtotal: 7m, 2wp, 2i, 3a, 1lhl"));
        assertTrue(combined.contains("Variable · Melee: 3m or 6m, 1wp"));
        assertTrue(combined.contains("Scaling · Melee: 4m + 1m per die"));
        assertTrue(combined.contains("Upgrade · Melee: —(1m, 1wp)"));
        assertTrue(combined.contains("Missing Charm · Melee: Unknown"));
        viewModel.inspect(row(viewModel, "Missing Charm"));
        assertEquals(
                "Charm definition unavailable.", viewModel.inspectionProperty().get().metadata());
        assertFalse(character.isDirty());

        viewModel.reset();
        assertEquals("Combined cost: —", viewModel.totalTextProperty().get());
        assertNull(viewModel.inspectionProperty().get());
        assertEquals(7, viewModel.ownedCharms().size());
    }

    @Test
    void refreshesDefinitionsAndPrunesRefundedSelections() {
        var character = new CharacterData();
        var charm = charm("Original", "3m");
        var definitions = new HashMap<>(Map.of(charm.getId(), charm));
        var viewModel = new GameplayCharmsViewModel(character, definitions::get);
        assertTrue(viewModel.ownedCharms().isEmpty());
        character.addCharm(purchase(charm));
        var owned = viewModel.ownedCharms().getFirst();
        owned.includedProperty().set(true);
        viewModel.inspect(owned);

        var revised = charm("Revised", "4m, 1wp");
        revised.setId(charm.getId());
        revised.setFullText("Revised description");
        definitions.put(revised.getId(), revised);
        viewModel.refresh();
        assertSame(owned, viewModel.ownedCharms().getFirst());
        assertEquals("Revised · Melee", owned.toString());
        assertEquals("Revised description", viewModel.inspectionProperty().get().description());
        assertTrue(viewModel.inspectionProperty().get().metadata().contains("Cost: 4m, 1wp"));
        assertEquals("Combined cost: 4m, 1wp", viewModel.totalTextProperty().get());

        character.removeCharm(charm.getId());
        assertTrue(viewModel.ownedCharms().isEmpty());
        assertNull(viewModel.inspectionProperty().get());
        assertEquals("Combined cost: —", viewModel.totalTextProperty().get());
        character.addCharm(purchase(charm));
        assertFalse(viewModel.ownedCharms().getFirst().includedProperty().get());
    }

    @Test
    void resolvesPurchasedEvocationsFromTheOwnedArtifact() {
        var character = new CharacterData();
        var weapon = new Weapon("Inherited Blade");
        weapon.setType(Weapon.WeaponType.ARTIFACT);
        character.getWeapons().add(weapon);
        var evocation = new Evocation();
        evocation.setArtifactId(weapon.getInstanceId());
        evocation.setName("Gathering Light");
        evocation.setCost("3m");
        character.saveEvocation(evocation);
        character.addCharm(purchase(evocation));

        var viewModel =
                new GameplayCharmsViewModel(
                        character, id -> character.resolveCharm(id, ignored -> null));
        var owned = viewModel.ownedCharms().getFirst();
        assertEquals("Gathering Light · Inherited Blade", owned.toString());
        owned.includedProperty().set(true);
        assertEquals("Combined cost: 3m", viewModel.totalTextProperty().get());
    }

    private static GameplayCharmsViewModel.OwnedCharm row(
            GameplayCharmsViewModel model, String name) {
        return model.ownedCharms().stream()
                .filter(row -> row.toString().startsWith(name + " · "))
                .findFirst()
                .orElseThrow();
    }

    private static SolarCharm charm(String name, String cost) {
        var charm = new SolarCharm();
        charm.setName(name);
        charm.setAbility("Melee");
        charm.setCost(cost);
        return charm;
    }

    private static PurchasedCharm purchase(Charm charm) {
        return new PurchasedCharm(charm.getId(), charm.getName(), charm.getAbility());
    }
}
