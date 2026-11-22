package com.vibethema.service;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.vibethema.model.Caste;
import com.vibethema.model.CharacterData;
import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.AnimaAbility;
import com.vibethema.model.mystic.AnimaLevel;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.Spell;
import com.vibethema.model.traits.Merit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfExportReferenceSectionsTest {
    @TempDir Path directory;
    private String previousDataDirectory;

    @BeforeEach
    void configure() {
        previousDataDirectory = System.setProperty("vibethema.data.dir", directory.toString());
    }

    @AfterEach
    void restoreDataDirectory() {
        if (previousDataDirectory == null) {
            System.clearProperty("vibethema.data.dir");
        } else {
            System.setProperty("vibethema.data.dir", previousDataDirectory);
        }
    }

    @Test
    void printsAnimaAndMeritsOnTheFirstPageAndStartsCharmsOnTheNext() throws Exception {
        Path source = directory.resolve("official/test-source");
        Files.createDirectories(source.resolve("anima"));
        Files.writeString(
                source.resolve("manifest.json"),
                "{\"sourceId\":\"test-source\",\"exaltTypes\":[\"SOLAR\"]}");
        var universal =
                new AnimaAbility(
                        "universal",
                        "test-source",
                        List.of("SOLAR"),
                        List.of(),
                        "Universal Anima Effects",
                        "Universal description.\n" + "A line of universal rules.\n".repeat(64),
                        List.of("Universal effect."));
        var levels =
                new AnimaAbility(
                        "levels",
                        "test-source",
                        List.of("SOLAR"),
                        List.of(),
                        "Anima Levels",
                        "",
                        List.of(),
                        List.of(new AnimaLevel("Glowing", "Glowing description.")));
        var dawn =
                new AnimaAbility(
                        "dawn",
                        "test-source",
                        List.of("SOLAR"),
                        List.of("DAWN"),
                        "Dawn Anima Effects",
                        "",
                        List.of("Dawn effect."));
        var night =
                new AnimaAbility(
                        "night",
                        "test-source",
                        List.of("SOLAR"),
                        List.of("NIGHT"),
                        "Night Anima Effects",
                        "",
                        List.of("Night effect."));
        Files.writeString(
                source.resolve("anima/anima.json"),
                new Gson()
                        .toJson(Map.of("animaAbilities", List.of(universal, levels, dawn, night))));
        Path charms = Files.createDirectories(source.resolve("charms/solar"));
        Files.writeString(
                charms.resolve("melee.json"),
                CharmFixtures.solar(
                        "test-source", "Melee", "[{\"id\":\"sample\",\"name\":\"Sample Charm\"}]"));

        var character = new CharacterData();
        character.exaltTypeProperty().set(ExaltType.SOLAR);
        character.casteProperty().set(Caste.DAWN);
        character
                .getMerits()
                .add(new Merit("merit", "definition", "Allies", 3, "Friends in the city."));
        character.getMerits().add(new Merit("custom", null, "Local Guide", 1, "Knows the roads."));
        character.getMerits().add(new Merit("blank", null, " ", 1, "Unfinished row."));
        character.addCharm(new PurchasedCharm("sample", "Sample Charm", "Melee"));
        character.getSpells().add(new Spell("Sample Spell", Spell.Circle.TERRESTRIAL));
        Path pdf = export(character);

        try (var document = Loader.loadPDF(pdf.toFile())) {
            var stripper =
                    new PDFTextStripper() {
                        @Override
                        protected void writeString(String text, List<TextPosition> positions)
                                throws IOException {
                            if (text.equals("MERITS")) {
                                assertTrue(
                                        positions.getFirst().getX()
                                                > positions.getFirst().getPageWidth() / 2);
                            }
                            super.writeString(text, positions);
                        }
                    };
            stripper.setEndPage(1);
            String firstPage = stripper.getText(document);
            for (String entry :
                    List.of(
                            "ANIMA EFFECTS",
                            "Universal description.",
                            "Universal effect.",
                            "Glowing description.",
                            "Dawn effect.",
                            "Allies (3 dots)",
                            "Friends in the city.",
                            "Local Guide (1 dot)",
                            "Knows the roads.")) {
                assertTrue(firstPage.contains(entry), entry);
            }
            assertTrue(firstPage.indexOf("ANIMA EFFECTS") < firstPage.indexOf("MERITS"));
            assertFalse(firstPage.contains("Night effect."));
            assertFalse(firstPage.contains("Unfinished row."));
            assertFalse(firstPage.contains("Sample Charm"));
            assertFalse(firstPage.contains("Sample Spell"));

            assertEquals(2, document.getNumberOfPages());
            stripper.setStartPage(2);
            stripper.setEndPage(2);
            String secondPage = stripper.getText(document);
            assertTrue(secondPage.startsWith("CHARMS"));
            assertTrue(secondPage.contains("Sample Charm"));
            assertTrue(secondPage.contains("Sample Spell"));
        }
    }

    @Test
    void printsMeritsWithoutAnimaDataAndContinuesLongDescriptionsAcrossPages() throws Exception {
        var character = new CharacterData();
        character.casteProperty().set(Caste.DAWN);
        character
                .getMerits()
                .add(
                        new Merit(
                                "merit",
                                null,
                                "Allies",
                                3,
                                "First paragraph.\n"
                                        + "A line of the merit description.\n".repeat(160)
                                        + "Final paragraph."));
        Path pdf = export(character);

        try (var document = Loader.loadPDF(pdf.toFile())) {
            assertTrue(document.getNumberOfPages() > 1);
            var stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            assertFalse(text.contains("ANIMA EFFECTS"));
            assertTrue(text.contains("Allies (3 dots)"));
            assertTrue(text.contains("First paragraph."));
            assertTrue(text.contains("Final paragraph."));
        }
    }

    private Path export(CharacterData character) throws IOException {
        Path pdf = directory.resolve("charms.pdf");
        new PdfExportService().exportCharmsToPdf(character, pdf.toFile(), new CharmDataService());
        return pdf;
    }
}
