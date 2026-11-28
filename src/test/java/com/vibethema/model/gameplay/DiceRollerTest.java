package com.vibethema.model.gameplay;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.vibethema.model.gameplay.DiceRerollRule.Keep;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import com.vibethema.model.gameplay.DiceRerollRule.Target;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Reroll;
import com.vibethema.model.gameplay.DiceRoller.Rules;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class DiceRollerTest {
    @Test
    void scoresFinalFacesAfterOneTimeAndRepeatedRerolls() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(1, 5, 1, 1, 10);
        var original = DiceRoller.roll(2, Rules.DEFAULT, random);

        var once =
                DiceRoller.reroll(
                        original,
                        new DiceRerollRule(Mode.ONCE, Target.FACES, Set.of(1), 0, Keep.NEW),
                        random);
        assertEquals(List.of(1, 5), once.faces());
        assertTrue(once.botch());
        assertEquals(List.of(new Reroll(0, 1, 1, 1, 0)), once.rerolls());

        var repeated =
                DiceRoller.reroll(
                        once,
                        new DiceRerollRule(
                                Mode.UNTIL_NONE_MATCH, Target.FACES, Set.of(1), 0, Keep.NEW),
                        random);
        assertEquals(List.of(10, 5), repeated.faces());
        assertEquals(2, repeated.successes());
        assertFalse(repeated.botch());
        assertEquals(3, repeated.rerolls().size());
        assertTrue(original.rerolls().isEmpty());
    }

    @Test
    void limitsSuccessfulDiceLowestFirstAndKeepsTheLowerFace() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(9, 6, 10, 1, 10, 3);
        Rules rules = new Rules(6, Doubling.TENS, true);
        var original = DiceRoller.roll(4, rules, random);

        var rerolled =
                DiceRoller.reroll(
                        original,
                        new DiceRerollRule(Mode.ONCE, Target.SUCCESSES, Set.of(), 2, Keep.LOWER),
                        random);
        assertEquals(List.of(3, 6, 10, 1), rerolled.faces());
        assertEquals(3, rerolled.successes());
        assertEquals(
                List.of(new Reroll(1, 6, 10, 6, 0), new Reroll(0, 9, 3, 3, 0)), rerolled.rerolls());
    }

    @Test
    void higherFaceCanBeKeptAndFailureUsesTheOriginalTargetNumber() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(6, 5, 3);
        var original = DiceRoller.roll(2, new Rules(6, Doubling.TENS, true), random);

        var rerolled =
                DiceRoller.reroll(
                        original,
                        new DiceRerollRule(Mode.ONCE, Target.FAILURES, Set.of(), 0, Keep.HIGHER),
                        random);
        assertEquals(List.of(6, 5), rerolled.faces());
        assertEquals(List.of(new Reroll(1, 5, 3, 5, 0)), rerolled.rerolls());
    }

    @Test
    void retainedSuccessesCountForEveryDiscardedFaceAndPreventBotching() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(1, 11)).thenReturn(10, 10, 1);
        var original = DiceRoller.roll(1, Rules.DEFAULT, random);

        var rerolled =
                DiceRoller.reroll(
                        original,
                        new DiceRerollRule(
                                Mode.UNTIL_NONE_MATCH,
                                Target.FACES,
                                Set.of(10),
                                0,
                                Keep.RETAIN_SUCCESSES),
                        random);
        assertEquals(List.of(1), rerolled.faces());
        assertEquals(4, rerolled.successes());
        assertFalse(rerolled.botch());
        assertTrue(rerolled.rerolls().stream().allMatch(reroll -> reroll.retainedSuccesses() == 2));
    }

    @Test
    void rejectsRerollingEveryFaceIndefinitely() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new DiceRerollRule(
                                Mode.UNTIL_NONE_MATCH,
                                Target.FACES,
                                Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10),
                                0,
                                Keep.NEW));
    }
}
