package com.vibethema.viewmodel.experience;

import com.vibethema.model.CharacterData;
import com.vibethema.model.logic.ExperienceRuleEngine.ExperienceStatus;
import com.vibethema.model.progression.XpAward;
import com.vibethema.model.progression.XpExpenditure;
import com.vibethema.viewmodel.MainViewModel.CheckpointRequest;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.ViewModel;
import java.util.ArrayList;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

public class ExperienceViewModel implements ViewModel {
    private final CharacterData data;
    private final ObservableList<XpAwardRowViewModel> awards = FXCollections.observableArrayList();

    public ExperienceViewModel(CharacterData data) {
        this.data = data;
        data.getXpAwards().addListener((javafx.beans.InvalidationListener) ignored -> syncAwards());
        syncAwards();
    }

    private void syncAwards() {
        awards.setAll(data.getXpAwards().stream().map(XpAwardRowViewModel::new).toList());
    }

    public ObservableList<XpAwardRowViewModel> getAwards() {
        return awards;
    }

    public boolean addAward(String description, int amount, boolean solar) {
        return solar ? addAward(description, 0, amount) : addAward(description, amount, 0);
    }

    public boolean addAward(String description, int regularAmount, int solarAmount) {
        if (description == null
                || description.isBlank()
                || regularAmount < 0
                || solarAmount < 0
                || (regularAmount == 0 && solarAmount == 0)) return false;

        String title = description.strip();
        var entries = new ArrayList<XpAward>(2);
        if (regularAmount > 0) entries.add(new XpAward(title, regularAmount, false));
        if (solarAmount > 0) entries.add(new XpAward(title, solarAmount, true));
        checkpoint("Add XP award", "experience_log");
        data.getXpAwards().addAll(entries);
        return true;
    }

    public void removeAward(XpAward award) {
        if (!data.getXpAwards().contains(award)) return;
        checkpoint("Remove XP award", "experience_log");
        data.getXpAwards().remove(award);
    }

    public boolean addExpenditure(String description, int amount, boolean solar) {
        if (!validEntry(description, amount)) return false;
        checkpoint("Record XP expenditure", "experience_spending");
        data.getXpExpenditures().add(new XpExpenditure(description.strip(), amount, solar));
        return true;
    }

    public void removeExpenditure(XpExpenditure expense) {
        if (!data.getXpExpenditures().contains(expense)) return;
        checkpoint("Remove XP expenditure", "experience_spending");
        data.getXpExpenditures().remove(expense);
    }

    public ReadOnlyObjectProperty<ExperienceStatus> experienceStatusProperty() {
        return data.experienceStatusProperty();
    }

    public ExperienceStatus getExperienceStatus() {
        return data.getExperienceStatus();
    }

    private static boolean validEntry(String description, int amount) {
        return description != null && !description.isBlank() && amount > 0;
    }

    private static void checkpoint(String description, String target) {
        Messenger.publish(
                "RECORD_UNDO_CHECKPOINT", new CheckpointRequest("Experience", description, target));
    }
}
