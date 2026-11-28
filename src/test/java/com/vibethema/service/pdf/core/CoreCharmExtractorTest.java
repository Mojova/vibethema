package com.vibethema.service.pdf.core;

import static org.junit.jupiter.api.Assertions.*;

import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.PrerequisiteRule;
import com.vibethema.model.mystic.SolarCharm;
import com.vibethema.service.CharmJson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CoreCharmExtractorTest {
    @TempDir Path output;

    @Test
    void importsAdditionalAbilityMinimumsFromAWrappedLine() throws IOException {
        var charms =
                extractMelee(
                        """
                        Twofold Technique
                        Cost: 1m; Mins: Melee 3,
                        Martial Arts 2, Essence 1
                        Type: Reflexive
                        Keywords: None
                        Duration: Instant
                        Prerequisite Charms: None
                        The wielder moves.
                        """);
        var charm = assertInstanceOf(SolarCharm.class, charms.getFirst());
        assertEquals("Melee", charm.getAbility());
        assertEquals(3, charm.getMinAbility());
        assertEquals(Map.of("Martial Arts", 2), charm.getAdditionalAbilityMinimums());
        assertEquals(1, charm.getMinEssence());
        assertEquals("Reflexive", charm.getType());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "One Step, An Unusually Long\nName That Continues Across The Page",
                "One\nStep, An Unusually Long Name That Continues Across The Page",
                "One Step,\nAn Unusually Long\nName That Continues Across The Page"
            })
    void keepsWrappedPrerequisitesAndAnInterleavedSidebarOutOfTheDescription(String prerequisite)
            throws IOException {
        List<Charm> charms =
                extractMelee(
                        """
                        One Step, An Unusually Long Name That Continues Across The Page
                        Cost: 1m; Mins: Melee 1, Essence 1
                        Type: Reflexive
                        Keywords: None
                        Duration: Instant
                        Prerequisite Charms: None
                        The wielder moves.

                        Follow-Up Technique
                        Cost: 2m; Mins: Melee 3,
                        Essence 2
                        Type: Supplemental Keywords: None
                        ON TWISTED WORDS TECHNIQUE
                        A sidebar interrupts the metadata.
                        Duration: Instant
                        Prerequisite Charms: %s
                        The wielder moves again.
                        """
                                .formatted(prerequisite));
        Charm followUp = charms.get(1);
        assertEquals("Supplemental", followUp.getType());
        assertEquals("Instant", followUp.getDuration());
        assertEquals(3, followUp.getMinAbility());
        assertEquals(2, followUp.getMinEssence());
        assertTrue(followUp.getKeywords().isEmpty());
        assertEquals("The wielder moves again.", followUp.getFullText());
        var ids = new HashSet<String>();
        followUp.getPrerequisites().collectCharmIds(ids);
        assertEquals(Set.of(charms.getFirst().getId()), ids);
    }

    @Test
    void resolvesAWrappedBridgeAgainstPreviouslyParsedCharms() throws IOException {
        List<Charm> charms =
                extractMelee(
                        """
                        Anchor Technique
                        Cost: 1m; Mins: Melee 1, Essence 1
                        Type: Reflexive
                        Keywords: None
                        Duration: Instant
                        Prerequisite Charms: None
                        The wielder stands firm.

                        Bridge Technique
                        Cost: 2m; Mins: Melee 3, Essence 2
                        Type: Supplemental
                        Keywords: Bridge
                        Duration: Instant
                        Prerequisite Charms: Anchor Technique or any 2
                        Melee Charms
                        The wielder surges forward.
                        """);
        Charm bridge = charms.get(1);
        assertEquals("The wielder surges forward.", bridge.getFullText());
        PrerequisiteRule rule = bridge.getPrerequisites();
        assertEquals("anyOf", rule.getType());
        assertEquals(charms.getFirst().getId(), rule.getOptions().getFirst().getCharmId());
        PrerequisiteRule alternate = rule.getOptions().get(1);
        assertEquals("countFromAbilities", alternate.getType());
        assertEquals(List.of("Melee"), alternate.getAbilities());
        assertEquals(2, alternate.getCount());
    }

    private List<Charm> extractMelee(String text) throws IOException {
        new CoreCharmExtractor("test-source", output).extractAndSave(text);
        return new CharmJson().read(output.resolve("charms/solar/melee.json")).charms;
    }
}
