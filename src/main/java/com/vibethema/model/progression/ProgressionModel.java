package com.vibethema.model.progression;

import com.vibethema.model.CharacterData;
import com.vibethema.model.CharacterSaveState;
import com.vibethema.model.logic.ExperienceRuleEngine;
import com.vibethema.model.logic.ExperienceRuleEngine.ExperienceStatus;
import com.vibethema.model.traits.MeritReference;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

public class ProgressionModel {
    private final ObservableList<XpAward> xpAwards =
            FXCollections.observableArrayList(x ->
                    new javafx.beans.Observable[] {
                        x.descriptionProperty(), x.amountProperty(), x.isSolarProperty()
                    });

    private final ObservableList<XpExpenditure> xpExpenditures =
            FXCollections.observableArrayList();
    private final ReadOnlyObjectWrapper<ExperienceStatus> experienceStatus =
            new ReadOnlyObjectWrapper<>(new ExperienceStatus());
    private CharacterSaveState creationSnapshot;
    private Map<String, Integer> solarAllocations = Map.of();
    private Function<String, MeritReference> meritLookup = id -> null;

    public ProgressionModel(Consumer<Void> dirtyListener) {
        javafx.beans.InvalidationListener changed = ignored -> dirtyListener.accept(null);
        xpAwards.addListener(changed);
        xpExpenditures.addListener(changed);
    }

    public void setMeritLookup(Function<String, MeritReference> meritLookup) {
        this.meritLookup = meritLookup;
    }

    public ObservableList<XpAward> getXpAwards() {
        return xpAwards;
    }

    public ObservableList<XpExpenditure> getXpExpenditures() {
        return xpExpenditures;
    }

    public CharacterSaveState getCreationSnapshot() {
        return creationSnapshot;
    }

    public void setCreationSnapshot(CharacterSaveState snapshot) {
        creationSnapshot = snapshot;
        solarAllocations = Map.of();
    }

    public void restoreSolarAllocations(Map<String, Integer> allocations) {
        solarAllocations = allocations == null ? Map.of() : Map.copyOf(allocations);
    }

    public void refresh(CharacterData character) {
        var status =
                ExperienceRuleEngine.calculateStatus(
                        character, creationSnapshot, meritLookup, solarAllocations);
        solarAllocations = status.solarAllocations();
        experienceStatus.set(status);
    }

    public ReadOnlyObjectProperty<ExperienceStatus> experienceStatusProperty() {
        return experienceStatus.getReadOnlyProperty();
    }
}
