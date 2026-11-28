package com.vibethema.model.gameplay;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.model.CharacterData;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.CraftAbility;
import com.vibethema.model.traits.MartialArtsStyle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DicePoolExpressionTest {
    private DicePoolTraits traits;

    @BeforeEach
    void createTraits() {
        var character = new CharacterData();
        character.getAttribute(Attribute.STRENGTH).set(3);
        character.getAbility(Ability.MELEE).set(4);
        character.getCasteAbility(Ability.MELEE).set(true);
        character.getFavoredAbility(Ability.CRAFT).set(true);
        character
                .getCrafts()
                .addAll(
                        new CraftAbility("Weaponsmithing", 2),
                        new CraftAbility("WEAPONSMITHING", 3));
        character
                .getMartialArtsStyles()
                .add(new MartialArtsStyle(null, "Tiger \"Claw\" \\ Style", 4));
        character.addCharm(new PurchasedCharm("tiger", "Tiger Charm", "Tiger \"Claw\" \\ Style"));
        traits = new DicePoolTraits(character);
    }

    @ParameterizedTest
    @CsvSource({
        "13, 13",
        "13 + 4 + 2, 19",
        "STR + melee + 2, 9",
        "strength + MELEE, 7",
        "2 + 3 * 4, 14",
        "(2 + 3) * 4, 20",
        "20 / 2 / 2, 5",
        "1 / 3 * 6, 2",
        "-(-2) + +1, 3",
        "melee - 6, 0",
        "occult, 0",
        "1000, 1000",
        "100000000000000000000 - 99999999999999999999, 1",
        "Craft (\"weaponsmithing\") + str, 6",
        "str + melee + excellency, 14",
        "MELEE + Strength + 3 - 1 + EXCELLENCY, 16",
        "(str + melee) + excellency - 2, 12",
        "str + Craft (\"weaponsmithing\") + excellency, 12"
    })
    void resolvesValidPools(String input, int expected) {
        assertEquals(expected, DicePoolExpression.evaluate(input, traits));
    }

    @ParameterizedTest
    @CsvSource({
        "13+, Expected a number or trait",
        "(2 + 3, Expected",
        "str + melle, Unknown trait: melle",
        "4 / (2 - 2), Cannot divide by zero",
        "5 / 2, whole number",
        "1001, at most 1000 dice",
        "2 3, Unexpected",
        "craft(\"\"), Unknown trait",
        "str + archery + excellency, No Excellency for Archery",
        "str + 4 + excellency, Use one Attribute and one Ability",
        "str + dex + excellency, Use one Attribute and one Ability",
        "str + melee + archery + excellency, Use one Attribute and one Ability",
        "str + melee + excellency + dex, Use one Attribute and one Ability",
        "str + melee + excellency + excellency, Use excellency once per roll"
    })
    void rejectsInvalidPools(String input, String expectedMessage) {
        var error =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> DicePoolExpression.evaluate(input, traits));
        assertTrue(error.getMessage().contains(expectedMessage));
    }

    @Test
    void completesOnlyTheOperandAtTheCaret() {
        String input = "str + MELEx + 2";
        var completion =
                DicePoolExpression.complete(input, "str + MEL".length(), traits).orElseThrow();
        assertEquals(1, completion.suggestions().size());
        var melee = completion.suggestions().getFirst();
        assertEquals("melee", melee.expression());
        assertEquals("Melee · 4 dots", melee.label());
        assertEquals("MELEx", input.substring(completion.start(), completion.end()));
        assertEquals(
                "str + melee + 2",
                input.substring(0, completion.start())
                        + melee.expression()
                        + input.substring(completion.end()));
        assertTrue(DicePoolExpression.complete("13 + 4", 6, traits).isEmpty());
        assertTrue(DicePoolExpression.complete("13 mel", 6, traits).isEmpty());
    }

    @Test
    void completesQuotedTraitsWithValidEscapesAndCurrentRatings() {
        String input = "dex + ma(\"Tig\") + 2";
        var completion =
                DicePoolExpression.complete(input, "dex + ma(\"Ti".length(), traits).orElseThrow();
        var tiger = completion.suggestions().getFirst();
        assertEquals("ma(\"Tig\")", input.substring(completion.start(), completion.end()));
        assertEquals("ma(\"Tiger \\\"Claw\\\" \\\\ Style\")", tiger.expression());
        assertEquals(4, DicePoolExpression.evaluate(tiger.expression(), traits));
        assertEquals(
                14,
                DicePoolExpression.evaluate(
                        "str + " + tiger.expression() + " + excellency", traits));

        String unfinished = "craft(\"Wea";
        var craft =
                DicePoolExpression.complete(unfinished, unfinished.length(), traits).orElseThrow();
        assertEquals(1, craft.suggestions().size());
        assertEquals("WEAPONSMITHING (Craft) · 3 dots", craft.suggestions().getFirst().label());
    }

    @Test
    void completesExcellencyWithItsCurrentBonusInsideAnExpression() {
        String prefix = "(str + melee + EX";
        String input = prefix + ") + 2";
        var completion = DicePoolExpression.complete(input, prefix.length(), traits).orElseThrow();
        var excellency = completion.suggestions().getFirst();
        assertEquals("excellency", excellency.expression());
        assertEquals("Excellency · +7 dice", excellency.label());
        assertEquals("EX", input.substring(completion.start(), completion.end()));
        String completed =
                input.substring(0, completion.start())
                        + excellency.expression()
                        + input.substring(completion.end());
        assertEquals("(str + melee + excellency) + 2", completed);
        assertEquals(16, DicePoolExpression.evaluate(completed, traits));
    }

    @ParameterizedTest
    @CsvSource({"str + archery + ex", "str + ex", "str + melee + excellency + ex"})
    void onlySuggestsAnAvailableExcellency(String input) {
        assertTrue(DicePoolExpression.complete(input, input.length(), traits).isEmpty());
    }
}
