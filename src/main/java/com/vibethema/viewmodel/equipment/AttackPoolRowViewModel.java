package com.vibethema.viewmodel.equipment;

import com.vibethema.model.CharacterData;
import com.vibethema.model.combat.AttackPoolData;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.traits.MartialArtsStyle;
import com.vibethema.viewmodel.MainViewModel.CheckpointRequest;
import com.vibethema.viewmodel.util.Messenger;
import java.util.List;
import java.util.Objects;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

public class AttackPoolRowViewModel {
    private final CharacterData character;
    private final Weapon weapon;
    private final StringProperty name = new SimpleStringProperty();
    private final StringProperty status = new SimpleStringProperty();
    private final StringProperty ability = new SimpleStringProperty();
    private final StringProperty withering = new SimpleStringProperty();
    private final StringProperty decisive = new SimpleStringProperty();
    private final StringProperty damage = new SimpleStringProperty();
    private final StringProperty parry = new SimpleStringProperty();

    public AttackPoolRowViewModel(CharacterData character, AttackPoolData pool) {
        this.character = character;
        this.weapon = pool.getWeapon();
        updatePool(pool);
        status.bind(
                Bindings.createStringBinding(
                        () -> weapon.isEquipped() ? "E" : "", weapon.equippedProperty()));
    }

    public void updatePool(AttackPoolData pool) {
        name.set(pool.getWeaponName());
        ability.set(pool.getAbilityName());
        withering.set(pool.getWitheringPool());
        decisive.set(String.valueOf(pool.getDecisivePool()));
        damage.set(String.valueOf(pool.getDamage()));
        parry.set(
                weapon.getRange() == Weapon.WeaponRange.CLOSE
                        ? String.valueOf(pool.getParry())
                        : "—");
    }

    public Weapon getWeapon() {
        return weapon;
    }

    public String getDefaultAbilityName() {
        return weapon.getDefaultAttackAbility().getDisplayName();
    }

    public List<MartialArtsStyle> getLearnedStyles() {
        return character.getMartialArtsStyles().stream()
                .filter(MartialArtsStyle::isLearned)
                .toList();
    }

    public BooleanBinding styleSelectionDisabled() {
        return Bindings.createBooleanBinding(
                () -> getLearnedStyles().isEmpty() && weapon.getMartialArtsStyleId() == null,
                character.getMartialArtsStyles(),
                weapon.martialArtsStyleIdProperty());
    }

    public String getAbilitySelectorId() {
        return "attack_ability_" + weapon.getInstanceId();
    }

    public void chooseStyle(MartialArtsStyle style) {
        if (style != null
                && (!style.isLearned() || !character.getMartialArtsStyles().contains(style)))
            return;
        String id = style == null ? null : style.getId();
        if (Objects.equals(id, weapon.getMartialArtsStyleId())) return;
        Messenger.publish(
                "RECORD_UNDO_CHECKPOINT",
                new CheckpointRequest(
                        "Stats",
                        "Change attack ability for " + weapon.getName(),
                        getAbilitySelectorId()));
        weapon.setMartialArtsStyleId(id);
    }

    public StringProperty nameProperty() {
        return name;
    }

    public StringProperty statusProperty() {
        return status;
    }

    public StringProperty abilityProperty() {
        return ability;
    }

    public StringProperty witheringProperty() {
        return withering;
    }

    public StringProperty decisiveProperty() {
        return decisive;
    }

    public StringProperty damageProperty() {
        return damage;
    }

    public StringProperty parryProperty() {
        return parry;
    }
}
