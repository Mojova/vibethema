package com.vibethema.viewmodel.stats;

import com.vibethema.model.CharacterData;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.Specialty;
import java.util.stream.Collectors;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.value.ObservableIntegerValue;
import javafx.beans.value.ObservableNumberValue;

public class DerivedStatViewModel {
    private final StringBinding summary;
    private final StringBinding details;

    public DerivedStatViewModel(
            CharacterData data,
            String title,
            Attribute attribute,
            Ability ability,
            ObservableIntegerValue base,
            ObservableNumberValue withSpecialty,
            boolean dicePool) {
        this(
                data,
                title,
                attribute,
                ability,
                base,
                withSpecialty,
                dicePool,
                new SimpleIntegerProperty());
    }

    public DerivedStatViewModel(
            CharacterData data,
            String title,
            Attribute attribute,
            Ability ability,
            ObservableIntegerValue base,
            ObservableNumberValue withSpecialty,
            boolean dicePool,
            ObservableIntegerValue armorMobilityPenalty) {
        var attributeDots = data.getAttribute(attribute);
        var abilityDots = data.getAbility(ability);
        var specialties = data.getSpecialties();
        var specialtyNames =
                Bindings.createStringBinding(
                        () ->
                                specialties.stream()
                                        .filter(s -> s.isNamedForAbility(ability))
                                        .map(Specialty::getName)
                                        .map(String::trim)
                                        .distinct()
                                        .collect(Collectors.joining(" or ")),
                        specialties);

        summary =
                Bindings.createStringBinding(
                        () -> {
                            String baseText = title + ": " + formatValue(base.get(), dicePool);
                            if (specialtyNames.get().isEmpty()
                                    || base.get() == withSpecialty.intValue()) {
                                return baseText;
                            }
                            return baseText
                                    + " · "
                                    + formatValue(withSpecialty.intValue(), dicePool)
                                    + " with "
                                    + specialtyNames.get();
                        },
                        base,
                        withSpecialty,
                        specialtyNames);

        details =
                Bindings.createStringBinding(
                        () -> {
                            String traits =
                                    attribute.getDisplayName()
                                            + " "
                                            + attributeDots.get()
                                            + " + "
                                            + ability.getDisplayName()
                                            + " "
                                            + abilityDots.get();
                            String baseCalculation =
                                    formatCalculation(
                                            traits,
                                            base.get(),
                                            dicePool,
                                            armorMobilityPenalty.get());
                            if (specialtyNames.get().isEmpty()) {
                                return baseCalculation;
                            }
                            return baseCalculation
                                    + "\nWith "
                                    + specialtyNames.get()
                                    + "\n"
                                    + formatCalculation(
                                            traits + " + 1",
                                            withSpecialty.intValue(),
                                            dicePool,
                                            armorMobilityPenalty.get());
                        },
                        attributeDots,
                        abilityDots,
                        base,
                        withSpecialty,
                        specialtyNames,
                        armorMobilityPenalty);
    }

    public StringBinding summaryProperty() {
        return summary;
    }

    public StringBinding detailsProperty() {
        return details;
    }

    private static String formatValue(int value, boolean dicePool) {
        return dicePool ? value + (value == 1 ? " die" : " dice") : Integer.toString(value);
    }

    private static String formatCalculation(
            String traits, int result, boolean dicePool, int armorMobilityPenalty) {
        if (dicePool) return traits + " = " + formatValue(result, true);
        String division = "(" + traits + ") ÷ 2";
        if (armorMobilityPenalty == 0) return division + " = " + result + " (rounded up)";
        String modifier =
                armorMobilityPenalty < 0
                        ? " − " + -(long) armorMobilityPenalty
                        : " + " + armorMobilityPenalty;
        return division + " (rounded up)" + modifier + " (armor) = " + result;
    }
}
