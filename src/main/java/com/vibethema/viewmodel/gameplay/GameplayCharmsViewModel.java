package com.vibethema.viewmodel.gameplay;

import com.vibethema.model.CharacterData;
import com.vibethema.model.gameplay.CharmActivationCost;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.Evocation;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.viewmodel.charms.CharmRequirementsText;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;

public final class GameplayCharmsViewModel {
    public static final class OwnedCharm {
        private final String id;
        private final ReadOnlyStringWrapper label = new ReadOnlyStringWrapper("");
        private final BooleanProperty included = new SimpleBooleanProperty();
        private Charm definition;

        private OwnedCharm(String id) {
            this.id = id;
        }

        public BooleanProperty includedProperty() {
            return included;
        }

        @Override
        public String toString() {
            return label.get();
        }
    }

    public record Inspection(String title, String metadata, String description) {}

    private final CharacterData character;
    private final Function<String, Charm> resolveCharm;
    private final ObservableList<OwnedCharm> rows =
            FXCollections.observableArrayList(row -> new Observable[] {row.label});
    private final SortedList<OwnedCharm> sortedRows =
            new SortedList<>(
                    rows,
                    Comparator.comparing(OwnedCharm::toString, String.CASE_INSENSITIVE_ORDER));
    private final ReadOnlyObjectWrapper<Inspection> inspection = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyStringWrapper totalText = new ReadOnlyStringWrapper();
    private OwnedCharm inspected;

    GameplayCharmsViewModel(CharacterData character, Function<String, Charm> resolveCharm) {
        this.character = character;
        this.resolveCharm = resolveCharm;
        character.getUnlockedCharms().addListener((InvalidationListener) ignored -> refresh());
        refresh();
    }

    public ObservableList<OwnedCharm> ownedCharms() {
        return sortedRows;
    }

    public ReadOnlyObjectProperty<Inspection> inspectionProperty() {
        return inspection.getReadOnlyProperty();
    }

    public ReadOnlyStringProperty totalTextProperty() {
        return totalText.getReadOnlyProperty();
    }

    public void inspect(OwnedCharm row) {
        inspected = row;
        refreshInspection();
    }

    public void refresh() {
        Map<String, PurchasedCharm> purchases = new LinkedHashMap<>();
        character
                .getUnlockedCharms()
                .forEach(purchase -> purchases.putIfAbsent(purchase.id(), purchase));
        if (inspected != null && !purchases.containsKey(inspected.id)) inspect(null);
        rows.removeIf(row -> !purchases.containsKey(row.id));

        Map<String, OwnedCharm> existing = new HashMap<>();
        rows.forEach(row -> existing.put(row.id, row));
        for (PurchasedCharm purchase : purchases.values()) {
            OwnedCharm row = existing.get(purchase.id());
            boolean isNew = row == null;
            if (isNew) row = new OwnedCharm(purchase.id());
            row.definition = resolveCharm.apply(row.id);
            String name = row.definition == null ? purchase.name() : row.definition.getName();
            String group =
                    row.definition == null ? purchase.ability() : row.definition.getAbility();
            if (row.definition instanceof Evocation || character.isArtifactEvocation(purchase)) {
                group = character.getArtifactName(group);
            }
            row.label.set(group == null || group.isBlank() ? name : name + " · " + group);
            if (isNew) {
                row.included.addListener(obs -> refreshCost());
                rows.add(row);
            }
        }
        refreshInspection();
        refreshCost();
    }

    void reset() {
        inspect(null);
        rows.forEach(row -> row.included.set(false));
        refresh();
    }

    private void refreshInspection() {
        if (inspected == null) {
            inspection.set(null);
            return;
        }
        Charm charm = inspected.definition;
        if (charm == null) {
            inspection.set(
                    new Inspection(inspected.toString(), "Charm definition unavailable.", ""));
            return;
        }
        String keywords =
                charm.getKeywords() == null || charm.getKeywords().isEmpty()
                        ? "None"
                        : String.join(", ", charm.getKeywords());
        String metadata =
                "Cost: "
                        + valueOrUnknown(charm.getCost())
                        + "\nType: "
                        + valueOrUnknown(charm.getType())
                        + "\nDuration: "
                        + valueOrUnknown(charm.getDuration())
                        + "\nKeywords: "
                        + keywords
                        + "\n"
                        + CharmRequirementsText.describe(
                                charm,
                                charm instanceof Evocation,
                                character,
                                this::resolveCharmName);
        inspection.set(new Inspection(inspected.toString(), metadata, charm.getFullText()));
    }

    private String resolveCharmName(String id) {
        Charm charm = resolveCharm.apply(id);
        return charm == null ? id : charm.getName();
    }

    private void refreshCost() {
        Map<String, BigInteger> amounts = new HashMap<>();
        var unresolved = new ArrayList<String>();
        boolean hasFixedCost = false;
        for (OwnedCharm row : sortedRows) {
            if (!row.included.get()) continue;
            String cost = row.definition == null ? null : row.definition.getCost();
            var fixed = CharmActivationCost.parseFixed(cost);
            if (fixed.isPresent()) {
                fixed.get().forEach((unit, value) -> amounts.merge(unit, value, BigInteger::add));
                hasFixedCost = true;
            } else {
                unresolved.add(row + ": " + valueOrUnknown(cost));
            }
        }
        if (unresolved.isEmpty()) {
            totalText.set(
                    "Combined cost: " + (hasFixedCost ? CharmActivationCost.format(amounts) : "—"));
        } else {
            String subtotal =
                    hasFixedCost
                            ? "Fixed subtotal: " + CharmActivationCost.format(amounts) + "\n"
                            : "";
            totalText.set(subtotal + "Costs to resolve:\n" + String.join("\n", unresolved));
        }
    }

    private static String valueOrUnknown(String value) {
        return value == null || value.isBlank() ? "Unknown" : value.strip();
    }
}
