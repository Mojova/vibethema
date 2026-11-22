package com.vibethema.viewmodel;

import com.vibethema.model.*;
import com.vibethema.model.logic.SorceryRules;
import com.vibethema.model.mystic.*;
import com.vibethema.service.CharmDataService;
import de.saxsys.mvvmfx.ViewModel;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ObservableList;

public class SorceryViewModel implements ViewModel {
    private final CharacterData data;
    private final CharmDataService charmDataService;
    private final BooleanProperty sorceryEnabled = new SimpleBooleanProperty();

    public SorceryViewModel(CharacterData data, CharmDataService charmDataService) {
        this.data = data;
        this.charmDataService = charmDataService;

        // Sorcery is enabled if the character has the "Terrestrial Circle Sorcery" charm
        sorceryEnabled.bind(
                Bindings.createBooleanBinding(
                        () -> SorceryRules.isInitiated(data, Spell.Circle.TERRESTRIAL),
                        data.getUnlockedCharms()));
    }

    public ObservableList<ShapingRitual> getShapingRituals() {
        return data.getShapingRituals();
    }

    public ObservableList<Spell> getSpells() {
        return data.getSpells();
    }

    public BooleanProperty sorceryEnabledProperty() {
        return sorceryEnabled;
    }

    public CharacterData getData() {
        return data;
    }

    public CharmDataService getCharmDataService() {
        return charmDataService;
    }

    public void addShapingRitual() {
        if (sorceryEnabled.get()) data.getShapingRituals().add(new ShapingRitual("", ""));
    }

    public void removeShapingRitual(ShapingRitual ritual) {
        data.getShapingRituals().remove(ritual);
    }

    public boolean addSpell(Spell spell) {
        var circle = Spell.Circle.fromString(spell.getCircle());
        if (!canLearnSpells(circle)
                || getSpells().stream()
                        .anyMatch(existing -> existing.getName().equals(spell.getName()))) {
            return false;
        }
        getSpells().add(spell);
        if (!data.getControlSpells().containsKey(circle)) setControlSpell(spell);
        return true;
    }

    public boolean canLearnSpells(Spell.Circle circle) {
        return circle != null && sorceryEnabled.get() && SorceryRules.isInitiated(data, circle);
    }

    public void setControlSpell(Spell spell) {
        if (canLearnSpells(Spell.Circle.fromString(spell.getCircle()))) {
            data.setControlSpell(spell);
        }
    }

    public void removeSpell(Spell spell) {
        getSpells().remove(spell);
    }
}
