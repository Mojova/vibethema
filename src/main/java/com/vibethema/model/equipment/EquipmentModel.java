package com.vibethema.model.equipment;

import java.util.function.Consumer;
import javafx.beans.Observable;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;

public class EquipmentModel {
    private final ObservableList<Weapon> weapons =
            FXCollections.observableArrayList(weapon ->
                    new Observable[] {
                        weapon.martialArtsStyleIdProperty(), weapon.specialtyIdProperty()
                    });
    private final ObservableList<Armor> armors =
            FXCollections.observableArrayList(armor ->
                    new Observable[] {
                        armor.soakProperty(),
                        armor.hardnessProperty(),
                        armor.mobilityPenaltyProperty()
                    });
    private final ObservableList<Hearthstone> hearthstones = FXCollections.observableArrayList();
    private final ObservableList<OtherEquipment> otherEquipment =
            FXCollections.observableArrayList();

    private final IntegerProperty armorSoak = new SimpleIntegerProperty(0);
    private final IntegerProperty totalHardness = new SimpleIntegerProperty(0);
    private final ReadOnlyIntegerWrapper armorMobilityPenalty = new ReadOnlyIntegerWrapper();

    private final Consumer<Void> dirtyListener;
    private final Runnable statUpdateTrigger;
    private boolean isImporting = false;

    public EquipmentModel(Consumer<Void> dirtyListener, Runnable statUpdateTrigger) {
        this.dirtyListener = dirtyListener;
        this.statUpdateTrigger = statUpdateTrigger;

        ChangeListener<Boolean> equippedListener =
                (property, oldValue, equipped) -> {
                    if (equipped && !isImporting) {
                        for (Armor armor : armors) {
                            if (armor.equippedProperty() != property) armor.setEquipped(false);
                        }
                    }
                    updateArmorStats();
                };
        armors.addListener(
                (ListChangeListener<Armor>)
                        c -> {
                            while (c.next()) {
                                c.getRemoved()
                                        .forEach(armor ->
                                                armor.equippedProperty()
                                                        .removeListener(equippedListener));
                                c.getAddedSubList()
                                        .forEach(armor ->
                                                armor.equippedProperty()
                                                        .addListener(equippedListener));
                            }
                            updateArmorStats();
                        });

        weapons.addListener(
                (javafx.collections.ListChangeListener<? super Weapon>)
                        c -> {
                            markDirty();
                            statUpdateTrigger.run();
                        });

        otherEquipment.addListener(
                (javafx.collections.ListChangeListener<? super OtherEquipment>)
                        c -> {
                            markDirty();
                            while (c.next()) {
                                if (c.wasAdded()) {
                                    for (OtherEquipment oe : c.getAddedSubList()) {
                                        oe.nameProperty().addListener((obs, ov, nv) -> markDirty());
                                        oe.descriptionProperty()
                                                .addListener((obs, ov, nv) -> markDirty());
                                        oe.artifactProperty()
                                                .addListener((obs, ov, nv) -> markDirty());
                                    }
                                }
                            }
                        });

        hearthstones.addListener(
                (javafx.collections.ListChangeListener<? super Hearthstone>) c -> markDirty());
    }

    public void setImporting(boolean importing) {
        this.isImporting = importing;
    }

    private void markDirty() {
        if (!isImporting) {
            dirtyListener.accept(null);
        }
    }

    private void updateArmorStats() {
        int soakVal = 0;
        int hardnessVal = 0;
        int mobilityPenalty = 0;
        for (Armor a : armors) {
            if (a.isEquipped()) {
                soakVal = a.getSoak();
                hardnessVal = a.getHardness();
                mobilityPenalty = a.getMobilityPenalty();
                break;
            }
        }
        armorSoak.set(soakVal);
        totalHardness.set(hardnessVal);
        armorMobilityPenalty.set(mobilityPenalty);
        markDirty();
        statUpdateTrigger.run();
    }

    public ObservableList<Weapon> getWeapons() {
        return weapons;
    }

    public ObservableList<Armor> getArmors() {
        return armors;
    }

    public ObservableList<Hearthstone> getHearthstones() {
        return hearthstones;
    }

    public ObservableList<OtherEquipment> getOtherEquipment() {
        return otherEquipment;
    }

    public IntegerProperty armorSoakProperty() {
        return armorSoak;
    }

    public IntegerProperty totalHardnessProperty() {
        return totalHardness;
    }

    public ReadOnlyIntegerProperty armorMobilityPenaltyProperty() {
        return armorMobilityPenalty.getReadOnlyProperty();
    }
}
