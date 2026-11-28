package com.vibethema.viewmodel.gameplay;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.vibethema.model.CharacterData;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import com.vibethema.model.gameplay.DiceRerollRule.Target;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Rules;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.CraftAbility;
import java.util.List;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GameplayViewModelTest {
    @Test
    void previewsCurrentTraitsAndRollsEveryDieWithStandardScoring() {
        var character = new CharacterData();
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(1, 6, 7, 8, 9, 10);
        var viewModel = new GameplayViewModel(character, random);
        viewModel.expressionProperty().set("str + melee + 2");
        character.getAttribute(Attribute.STRENGTH).set(2);
        character.getAbility(Ability.MELEE).set(2);
        assertEquals("6 dice", viewModel.poolMessageProperty().get());
        character.setDirty(false);

        viewModel.roll();
        var result = viewModel.resultProperty().get();
        assertEquals(List.of(1, 6, 7, 8, 9, 10), result.faces());
        assertEquals(5, result.successes());
        assertEquals(
                List.of(0, 0, 1, 1, 1, 2),
                result.faces().stream().map(result::successesFor).toList());
        assertFalse(result.botch());
        assertEquals("str + melee + 2", viewModel.expressionProperty().get());
        assertFalse(character.isDirty());

        viewModel.targetNumberProperty().set(9);
        viewModel.doublingProperty().set(Doubling.OFF);
        assertEquals(Rules.DEFAULT, viewModel.resultProperty().get().rules());
        assertEquals(1, viewModel.resultProperty().get().successesFor(7));
        assertEquals(2, viewModel.resultProperty().get().successesFor(10));
    }

    @ParameterizedTest
    @CsvSource({"4, SEVENS, 10", "9, SEVENS, 4", "7, EIGHTS, 7", "7, NINES, 6", "7, OFF, 4"})
    void appliesTheTargetBeforeDoubling(int target, Doubling doubling, int expectedSuccesses) {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(1, 4, 6, 7, 8, 9, 10);
        var viewModel = new GameplayViewModel(new CharacterData(), random);
        viewModel.expressionProperty().set("7");
        viewModel.targetNumberProperty().set(target);
        viewModel.doublingProperty().set(doubling);

        viewModel.roll();
        var result = viewModel.resultProperty().get();
        assertEquals(expectedSuccesses, result.successes());
        assertEquals(new Rules(target, doubling, true), result.rules());
        assertFalse(result.botch());
    }

    @Test
    void botchesDependOnTheTargetAndWhetherBotchesAreAllowed() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(10, 1, 1, 6, 1, 6, 1, 6);
        var viewModel = new GameplayViewModel(new CharacterData(), random);
        viewModel.expressionProperty().set("1");
        viewModel.doublingProperty().set(Doubling.OFF);

        viewModel.roll();
        assertEquals(1, viewModel.resultProperty().get().successes());
        assertEquals(1, viewModel.resultProperty().get().successesFor(10));
        viewModel.roll();
        assertTrue(viewModel.resultProperty().get().botch());
        viewModel.canBotchProperty().set(false);
        viewModel.roll();
        assertFalse(viewModel.resultProperty().get().botch());
        viewModel.canBotchProperty().set(true);
        viewModel.roll();
        assertFalse(viewModel.resultProperty().get().botch());

        viewModel.expressionProperty().set("2");
        viewModel.roll();
        assertTrue(viewModel.resultProperty().get().botch());
        viewModel.targetNumberProperty().set(4);
        viewModel.roll();
        assertEquals(1, viewModel.resultProperty().get().successes());
        assertFalse(viewModel.resultProperty().get().botch());
    }

    @Test
    void invalidAndZeroPoolsConsumeNoDice() {
        var random = mock(RandomGenerator.class);
        var viewModel = new GameplayViewModel(new CharacterData(), random);
        viewModel.expressionProperty().set("meele + 2");
        viewModel.roll();
        assertNull(viewModel.poolProperty().get());
        assertNull(viewModel.resultProperty().get());
        assertTrue(viewModel.poolMessageProperty().get().contains("Unknown trait"));

        viewModel.expressionProperty().set("str - 3");
        viewModel.roll();
        assertEquals("0 dice", viewModel.poolMessageProperty().get());
        assertEquals(List.of(), viewModel.resultProperty().get().faces());
        assertFalse(viewModel.resultProperty().get().botch());
        verifyNoInteractions(random);
    }

    @Test
    void previewsAndRollsTheFullExcellencyOnlyWhenTheCharacterHasIt() {
        var character = new CharacterData();
        character.getAttribute(Attribute.DEXTERITY).set(3);
        character.getAbility(Ability.MELEE).set(4);
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(7);
        var viewModel = new GameplayViewModel(character, random);
        viewModel.expressionProperty().set("dex + melee + excellency + 2");
        assertEquals("No Excellency for Melee.", viewModel.poolMessageProperty().get());
        viewModel.roll();
        verifyNoInteractions(random);

        character.getFavoredAbility(Ability.MELEE).set(true);
        assertEquals("16 dice", viewModel.poolMessageProperty().get());
        character.getFavoredAbility(Ability.MELEE).set(false);
        assertNull(viewModel.poolProperty().get());
        character.addCharm(new PurchasedCharm("melee", "Excellent Strike", "Melee"));
        assertEquals("16 dice", viewModel.poolMessageProperty().get());
        character.getAbility(Ability.MELEE).set(5);
        assertEquals("18 dice", viewModel.poolMessageProperty().get());

        viewModel.roll();
        assertEquals(18, viewModel.resultProperty().get().faces().size());
        character.removeCharm("melee");
        assertNull(viewModel.poolProperty().get());
    }

    @Test
    void appliesRerollsBeforeScoringAndUsesOriginalRulesForLaterRerolls() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(1, 5, 8, 6);
        var viewModel = new GameplayViewModel(new CharacterData(), random);
        viewModel.expressionProperty().set("2");
        viewModel.rerollModeProperty().set(Mode.ONCE);
        viewModel.roll();
        assertEquals(
                "Select at least one die face to reroll.", viewModel.rerollMessageProperty().get());
        verifyNoInteractions(random);

        viewModel.rerollFaces().add(1);
        viewModel.roll();
        var rolled = viewModel.resultProperty().get();
        assertEquals(List.of(8, 5), rolled.faces());
        assertEquals(1, rolled.successes());

        viewModel.targetNumberProperty().set(4);
        viewModel.rerollTargetProperty().set(Target.FAILURES);
        viewModel.rerollLast();
        var rerolled = viewModel.resultProperty().get();
        assertEquals(Rules.DEFAULT, rerolled.rules());
        assertEquals(List.of(8, 6), rerolled.faces());
        assertEquals(2, rerolled.rerolls().size());
        assertEquals(1, rerolled.successes());
    }

    @Test
    void changingNamedTraitsRefreshesPreviewAndCompletion() {
        var character = new CharacterData();
        var viewModel = new GameplayViewModel(character);
        viewModel.expressionProperty().set("craft(\"Weaponsmithing\") + 1");
        assertNull(viewModel.poolProperty().get());
        var craft = new CraftAbility("Weaponsmithing", 2);
        character.getCrafts().add(craft);
        assertEquals(3, viewModel.poolProperty().get());
        craft.setRating(4);
        assertEquals(5, viewModel.poolProperty().get());
        viewModel.expressionProperty().set("wea");
        assertEquals(
                "Weaponsmithing (Craft) · 4 dots",
                viewModel.suggestionsAt(3).orElseThrow().suggestions().getFirst().label());
        craft.setExpertise("Swordsmithing");
        assertTrue(viewModel.suggestionsAt(3).isEmpty());
    }
}
