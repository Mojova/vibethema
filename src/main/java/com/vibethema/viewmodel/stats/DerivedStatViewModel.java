package com.vibethema.viewmodel.stats;

import com.vibethema.model.CharacterData;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.Specialty;
import java.util.stream.Collectors;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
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
                                    formatCalculation(traits, base.get(), dicePool);
                            if (specialtyNames.get().isEmpty()) {
                                return baseCalculation;
                            }
                            return baseCalculation
                                    + "\nWith "
                                    + specialtyNames.get()
                                    + "\n"
                                    + formatCalculation(
                                            traits + " + 1", withSpecialty.intValue(), dicePool);
                        },
                        attributeDots,
                        abilityDots,
                        base,
                        withSpecialty,
                        specialtyNames);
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

    private static String formatCalculation(String traits, int result, boolean dicePool) {
        return dicePool
                ? traits + " = " + formatValue(result, true)
                : "(" + traits + ") ÷ 2 = " + result + " (rounded up)";
    }
}
