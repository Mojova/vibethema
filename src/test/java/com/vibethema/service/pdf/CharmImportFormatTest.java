package com.vibethema.service.pdf;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.CharmKind;
import com.vibethema.service.*;
import com.vibethema.service.pdf.core.CoreCharmExtractor;
import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class CharmImportFormatTest {
    @TempDir Path directory;

    @Test
    void extractorWritesNativeFamilyFoldersAndUnownedMartialArts() throws Exception {
        var solarIds =
                new CoreCharmExtractor("test-source", directory)
                        .extractAndSave(
                                """
                                Test Solar
                                Cost: 2m; Mins: Melee 2, Essence 1
                                Type: Supplemental
                                Keywords: None
                                Duration: Instant
                                Prerequisite Charms: None
                                The Solar strikes once.

                                Snake Style

                                Test Technique
                                Cost: 3m; Mins: Martial Arts 2, Essence 1
                                Type: Reflexive
                                Keywords: None
                                Duration: Instant
                                Prerequisite Charms: None
                                The martial artist dodges once.
                                """);
        Path solar = directory.resolve("charms/solar/melee.json");
        Path martial = directory.resolve("charms/martial_arts/snake-style.json");
        assertTrue(Files.exists(solar));
        assertTrue(Files.exists(martial));
        assertTrue(Files.exists(directory.resolve("charms/charm-schema.json")));
        CharmJson codec = new CharmJson();
        var solarCharm = codec.read(solar).charms.getFirst();
        assertEquals(ExaltType.SOLAR, solarCharm.getExaltType());
        assertEquals("The Solar strikes once.", solarCharm.getFullText());
        assertEquals(java.util.Map.of("Test Solar", solarCharm.getId()), solarIds);
        assertEquals(CharmKind.MARTIAL_ARTS, codec.read(martial).charms.getFirst().getKind());
        assertNull(codec.read(martial).charms.getFirst().getExaltType());
        assertFalse(
                JsonParser.parseString(Files.readString(martial))
                        .getAsJsonObject()
                        .has("exaltType"));
        assertFalse(Files.exists(directory.resolve("charms/melee.json")));
    }

    @Test
    void localCorePdfProducesLoadableCurrentFormatWithoutChangingReferenceFixtures()
            throws Exception {
        Path pdf = Path.of("data_source/core_book.pdf");
        Assumptions.assumeTrue(Files.exists(pdf), "Local Core PDF is unavailable");
        String previous = System.getProperty("vibethema.data.dir");
        System.setProperty("vibethema.data.dir", directory.toString());
        try {
            Path source = directory.resolve("official/exalted-3e-core");
            new PdfExtractor()
                    .extractAll(
                            pdf.toFile(),
                            new ImportContext(SourceManifest.coreBook(), source),
                            null);
            CharmDataService service = new CharmDataService();
            assertTrue(new SystemDataService().isCoreDataImported());
            var solar = service.loadCharmsForAbility("Archery", ExaltType.SOLAR);
            assertFalse(solar.isEmpty());
            assertTrue(
                    solar.stream()
                            .allMatch(c ->
                                    c.getKind() == CharmKind.EXALTED
                                            && c.getExaltType() == ExaltType.SOLAR));
            assertTrue(service.getGlobalCharmCount() > solar.size());
            String parentId =
                    DefinitionId.forCharm(
                            "exalted-3e-core",
                            CharmKind.EXALTED,
                            ExaltType.SOLAR,
                            "Awakening Eye",
                            "Awareness");
            String childId =
                    DefinitionId.forCharm(
                            "exalted-3e-core",
                            CharmKind.EXALTED,
                            ExaltType.SOLAR,
                            "Eye of the Unconquered Sun",
                            "Awareness");
            assertNotNull(service.findCharmById(parentId));
            assertTrue(
                    new com.google.gson.Gson()
                            .toJson(service.findCharmById(childId).getPrerequisites())
                            .contains(parentId));
            assertFalse(service.getAvailableMartialArtsStyles().isEmpty());
            for (String style : service.getAvailableMartialArtsStyles()) {
                var charms = service.loadCharmsForAbility(style, ExaltType.SOLAR);
                assertFalse(charms.isEmpty());
                assertTrue(
                        charms.stream()
                                .allMatch(c ->
                                        c.getKind() == CharmKind.MARTIAL_ARTS
                                                && c.getExaltType() == null));
            }
        } finally {
            if (previous == null) System.clearProperty("vibethema.data.dir");
            else System.setProperty("vibethema.data.dir", previous);
        }
    }
}
