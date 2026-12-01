package com.vibethema.viewmodel;

import com.vibethema.model.*;
import com.vibethema.model.combat.*;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.traits.*;
import com.vibethema.viewmodel.equipment.AttackPoolRowViewModel;
import com.vibethema.viewmodel.stats.AbilityRowViewModel;
import com.vibethema.viewmodel.stats.AttributeCategoryViewModel;
import com.vibethema.viewmodel.stats.CraftRowViewModel;
import com.vibethema.viewmodel.stats.DerivedStatViewModel;
import com.vibethema.viewmodel.stats.SpecialtyRowViewModel;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.ViewModel;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;

public class StatsViewModel implements ViewModel {
    private final CharacterData data;
    private final DerivedStatViewModel evasion;
    private final DerivedStatViewModel joinBattle;
    private final DerivedStatViewModel resolve;
    private final DerivedStatViewModel guile;
    private final IntegerProperty maTotalDots = new SimpleIntegerProperty(0);
    private final ObservableList<AttributeCategoryViewModel> attributeCategories =
            FXCollections.observableArrayList();
    private final ObservableList<AbilityRowViewModel> abilityRows =
            FXCollections.observableArrayList();
    private final ObservableList<AttackPoolRowViewModel> attackPoolRows =
            FXCollections.observableArrayList();
    private final ObservableList<CraftRowViewModel> craftRows = FXCollections.observableArrayList();
    private final ObservableList<SpecialtyRowViewModel> specialtyRows =
            FXCollections.observableArrayList();

    public StatsViewModel(CharacterData data) {
        this.data = data;
        evasion =
                new DerivedStatViewModel(
                        data,
                        "Evasion",
                        Attribute.DEXTERITY,
                        Ability.DODGE,
                        data.evasionProperty(),
                        data.evasionProperty().add(data.evasionBonusProperty()),
                        false,
                        data.armorMobilityPenaltyProperty());
        joinBattle =
                new DerivedStatViewModel(
                        data,
                        "Join Battle",
                        Attribute.WITS,
                        Ability.AWARENESS,
                        data.joinBattleProperty(),
                        data.joinBattleProperty().add(1),
                        true);
        resolve =
                new DerivedStatViewModel(
                        data,
                        "Resolve",
                        Attribute.WITS,
                        Ability.INTEGRITY,
                        data.resolveProperty(),
                        data.resolveProperty().add(data.resolveBonusProperty()),
                        false);
        guile =
                new DerivedStatViewModel(
                        data,
                        "Guile",
                        Attribute.MANIPULATION,
                        Ability.SOCIALIZE,
                        data.guileProperty(),
                        data.guileProperty().add(data.guileBonusProperty()),
                        false);

        // Initialize Row ViewModels
        attributeCategories.addAll(
                new AttributeCategoryViewModel(
                        data, Attribute.Category.PHYSICAL, SystemData.PHYSICAL_ATTRIBUTES),
                new AttributeCategoryViewModel(
                        data, Attribute.Category.SOCIAL, SystemData.SOCIAL_ATTRIBUTES),
                new AttributeCategoryViewModel(
                        data, Attribute.Category.MENTAL, SystemData.MENTAL_ATTRIBUTES));

        for (Ability ability : SystemData.ABILITIES) {
            abilityRows.add(new AbilityRowViewModel(data, ability));
        }

        // MA total dots for Brawl min-dot logic
        updateMaTotal();
        data.getMartialArtsStyles()
                .addListener(
                        (ListChangeListener<? super MartialArtsStyle>)
                                c -> {
                                    updateMaTotal();
                                    while (c.next()) {
                                        if (c.wasAdded()) {
                                            for (MartialArtsStyle mas : c.getAddedSubList()) {
                                                mas.ratingProperty()
                                                        .addListener(
                                                                (obs, ov, nv) -> updateMaTotal());
                                            }
                                        }
                                    }
                                });
        for (MartialArtsStyle mas : data.getMartialArtsStyles()) {
            mas.ratingProperty().addListener((obs, ov, nv) -> updateMaTotal());
        }

        // Sync attack pools
        updateAttackPoolRows();
        data.getAttackPools()
                .addListener(
                        (ListChangeListener<? super AttackPoolData>) c -> updateAttackPoolRows());

        // Sync Crafts
        updateCraftRows();
        data.getCrafts()
                .addListener((ListChangeListener<? super CraftAbility>) c -> updateCraftRows());

        // Sync Specialties
        updateSpecialtyRows();
        data.getSpecialties()
                .addListener((ListChangeListener<? super Specialty>) c -> updateSpecialtyRows());
    }

    private void updateCraftRows() {
        craftRows.setAll(
                data.getCrafts().stream().map(CraftRowViewModel::new).collect(Collectors.toList()));
    }

    private void updateSpecialtyRows() {
        specialtyRows.setAll(
                data.getSpecialties().stream()
                        .map(SpecialtyRowViewModel::new)
                        .collect(Collectors.toList()));
    }

    private void updateAttackPoolRows() {
        Map<Weapon, AttackPoolRowViewModel> existing = new HashMap<>();
        attackPoolRows.forEach(row -> existing.put(row.getWeapon(), row));
        var rows =
                data.getAttackPools().stream()
                        .map(pool -> {
                            var row = existing.get(pool.getWeapon());
                            if (row == null) return new AttackPoolRowViewModel(data, pool);
                            row.updatePool(pool);
                            return row;
                        })
                        .toList();
        if (!attackPoolRows.equals(rows)) attackPoolRows.setAll(rows);
    }

    private void updateMaTotal() {
        int total =
                data.getMartialArtsStyles().stream().mapToInt(MartialArtsStyle::getRating).sum();
        maTotalDots.set(total);
    }

    public CharacterData getData() {
        return data;
    }

    public DerivedStatViewModel getEvasion() {
        return evasion;
    }

    public DerivedStatViewModel getJoinBattle() {
        return joinBattle;
    }

    public DerivedStatViewModel getResolve() {
        return resolve;
    }

    public DerivedStatViewModel getGuile() {
        return guile;
    }

    public ObservableList<AttributeCategoryViewModel> getAttributeCategories() {
        return attributeCategories;
    }

    public ObservableList<AbilityRowViewModel> getAbilityRows() {
        return abilityRows;
    }

    public IntegerProperty maTotalDotsProperty() {
        return maTotalDots;
    }

    public ObservableList<AttackPoolRowViewModel> getAttackPoolRows() {
        return attackPoolRows;
    }

    public AbilityRowViewModel getCraftAbilityRow() {
        return abilityRows.stream()
                .filter(rvm -> rvm.getAbility() == Ability.CRAFT)
                .findFirst()
                .orElse(null);
    }

    public IntegerProperty personalMotesProperty() {
        return data.personalMotesProperty();
    }

    public IntegerProperty peripheralMotesProperty() {
        return data.peripheralMotesProperty();
    }

    public ObservableList<String> healthLevelsProperty() {
        return data.healthLevelsProperty();
    }

    public ObservableList<CraftRowViewModel> getCraftRows() {
        return craftRows;
    }

    public ObservableList<SpecialtyRowViewModel> getSpecialtyRows() {
        return specialtyRows;
    }

    public void addCraft(String expertise) {
        if (expertise == null || expertise.trim().isEmpty()) return;
        data.getCrafts().add(new CraftAbility(expertise.trim(), 0));
        markDirty();
    }

    public void editCraft(CraftAbility model, String newExpertise) {
        if (model == null || newExpertise == null || newExpertise.trim().isEmpty()) return;
        model.setExpertise(newExpertise.trim());
        markDirty();
    }

    public void deleteCraft(CraftAbility model) {
        if (model == null) return;
        data.getCrafts().remove(model);
        markDirty();
    }

    public void addSpecialty(String name, String ability) {
        if (name == null || name.trim().isEmpty()) return;
        data.getSpecialties().add(new Specialty(name.trim(), ability));
        markDirty();
    }

    public void editSpecialty(Specialty model, String newName, String newAbility) {
        if (model == null || newName == null || newName.trim().isEmpty()) return;
        model.setName(newName.trim());
        model.setAbility(newAbility);
        markDirty();
    }

    public void deleteSpecialty(Specialty model) {
        if (model == null) return;
        data.getSpecialties().remove(model);
        markDirty();
    }

    public void jumpToCharms(String abilityName) {
        Messenger.publish("jump_to_charms", abilityName);
    }

    public void markDirty() {
        data.setDirty(true);
    }

    public ObjectProperty<CharacterMode> modeProperty() {
        return data.modeProperty();
    }

    public void chooseCreationProfile(CreationProfile profile) {
        if (profile == null
                || data.isExperienced()
                || data.isImporting()
                || profile == data.getCreationProfile()) return;
        Messenger.publish(
                "RECORD_UNDO_CHECKPOINT",
                new MainViewModel.CheckpointRequest(
                        "Stats", "Change starting character profile", "stats_creation_profile"));
        data.creationProfileProperty().set(profile);
    }
}
