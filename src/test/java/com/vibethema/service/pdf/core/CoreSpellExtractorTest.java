package com.vibethema.service.pdf.core;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoreSpellExtractorTest {
    @TempDir Path output;

    @Test
    void parsesMetadataAcrossPageBreaksAndKeepsTheCircleFilenameLocaleIndependent()
            throws IOException {
        String text =
                """
                Celestial Circle Spells
                Test Spell
                Cost: Ritual, 3wp
                C H A P T E R  7
                EX3
                476

                Keywords: None
                Duration: Instant
                The first line of the spell description.
                M A R T I A L  A R T S  A N D  S O R C E R Y
                EX3
                477
                The rest of the spell description.
                Sorcerous Workings
                Unrelated section.
                """;
        var extractor = new CoreSpellExtractor();
        extractor.setOverrideOutputPath(output);
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            extractor.extractAndSave(text, "");
        } finally {
            Locale.setDefault(original);
        }

        var collection =
                JsonParser.parseString(Files.readString(output.resolve("spells/celestial.json")))
                        .getAsJsonObject();
        var spell = collection.getAsJsonArray("spells").get(0).getAsJsonObject();
        assertEquals("Instant", spell.get("duration").getAsString());
        assertTrue(spell.getAsJsonArray("keywords").isEmpty());
        assertEquals(
                "The first line of the spell description.\nThe rest of the spell description.",
                spell.get("description").getAsString());
    }

    @Test
    void rejectsIncompleteSpellMetadataBeforeWriting() {
        var extractor = new CoreSpellExtractor();
        extractor.setOverrideOutputPath(output);
        String text =
                """
                Terrestrial Circle Spells
                Incomplete Spell
                Cost: 10sm, 1wp
                Keywords: None
                A duration was missing from the source.
                """;
        assertThrows(IOException.class, () -> extractor.extractAndSave(text, ""));
        assertFalse(Files.exists(output.resolve("spells")));
    }
}
