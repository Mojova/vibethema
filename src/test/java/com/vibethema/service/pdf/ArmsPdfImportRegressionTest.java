package com.vibethema.service.pdf;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.vibethema.model.CharacterData;
import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.CharmErrata;
import com.vibethema.service.PdfExportService;
import com.vibethema.service.PdfExtractor;
import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.arms.ArmsBookImporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArmsPdfImportRegressionTest {
    private static final Path CORE_PDF = Path.of("data_source/core_book.pdf");
    private static final Path ARMS_PDF = Path.of("data_source/arms_of_the_chosen.pdf");
    private static final String CORE = SourceManifest.CORE_SOURCE_ID;
    private static final String ARMS = ArmsBookImporter.SOURCE_ID;
    private static final String DESIGN = "Design Beyond Limit";
    private static final String REFORGING = "Celestial Reforging Technique";

    @Test
    void armsErrataRevisesExistingCraftCharmsAndSurvivesReimports(@TempDir Path directory)
            throws IOException {
        assumeTrue(
                Files.isRegularFile(CORE_PDF) && Files.isRegularFile(ARMS_PDF),
                "Both local PDFs are needed for the Arms import regression");
        Path official = directory.resolve("official");
        var extractor = new PdfExtractor();
        IOException missingCore =
                assertThrows(
                        IOException.class,
                        () -> extractor.importBook(ARMS_PDF, ARMS, official, null));
        assertTrue(missingCore.getMessage().contains("Import Exalted Third Edition Core before"));
        extractor.importBook(CORE_PDF, CORE, official, null);
        Path coreCraftFile = official.resolve(CORE).resolve("charms/solar/craft.json");
        String coreCraft = Files.readString(coreCraftFile);

        String previous = System.getProperty("vibethema.data.dir");
        System.setProperty("vibethema.data.dir", directory.toString());
        try {
            var service = new CharmDataService();
            var baseDesign = craftCharm(service, DESIGN);
            var baseReforging = craftCharm(service, REFORGING);
            int baseCount = service.getGlobalCharmCount();
            var character = new CharacterData();
            PurchasedCharm purchase = new PurchasedCharm(baseDesign.getId(), DESIGN, "Craft", CORE);
            character.addCharm(purchase);

            extractor.importBook(ARMS_PDF, ARMS, official, null);
            assertTrue(extractor.isInstalled(ARMS, official));
            Path armsSource = official.resolve(ARMS);
            var installed = CharmErrata.read(armsSource);
            assertEquals(CORE, installed.targetSourceId());
            assertEquals(
                    Set.of(baseDesign.getId(), baseReforging.getId()),
                    installed.revisions().stream()
                            .map(CharmErrata.Revision::charmId)
                            .collect(Collectors.toSet()));
            service.invalidateIndex();
            assertRevisions(service, baseDesign, baseReforging);
            assertEquals(baseCount, service.getGlobalCharmCount());
            assertEquals(coreCraft, Files.readString(coreCraftFile));
            assertEquals(List.of(purchase), character.exportState().unlockedCharms);
            assertTrue(
                    service.findCharmById(baseReforging.getId())
                            .getPrerequisites()
                            .isSatisfied(character));
            assertExportUsesRevisedRules(directory, character, service);

            Charm customDesign = craftCharm(service, DESIGN);
            customDesign.setCost("1m");
            service.saveCharm(customDesign);
            assertEquals("1m", craftCharm(service, DESIGN).getCost());
            assertEquals("1m", service.findCharmById(baseDesign.getId()).getCost());
            service.deleteCustomCharm(customDesign);
            assertRevisions(service, baseDesign, baseReforging);

            extractor.importBook(CORE_PDF, CORE, official, null);
            extractor.importBook(ARMS_PDF, ARMS, official, null);
            assertEquals(installed, CharmErrata.read(armsSource));
            service.invalidateIndex();
            assertRevisions(service, baseDesign, baseReforging);

            Path damagedPdf = removeErrataPage(directory);
            IOException rejected =
                    assertThrows(
                            IOException.class,
                            () -> extractor.importBook(damagedPdf, ARMS, official, null));
            assertTrue(rejected.getMessage().contains("Craft (Errata)"));
            assertEquals(installed, CharmErrata.read(armsSource));
            service.invalidateIndex();
            assertRevisions(service, baseDesign, baseReforging);

            Files.move(armsSource, directory.resolve("removed-arms"));
            service.invalidateIndex();
            for (Charm base : List.of(baseDesign, baseReforging)) {
                assertEquals(base.getCost(), craftCharm(service, base.getName()).getCost());
                Charm restored = service.findCharmById(base.getId());
                assertEquals(base.getFullText(), restored.getFullText());
                assertNull(restored.getRulesRevisionSource());
            }
        } finally {
            if (previous == null) System.clearProperty("vibethema.data.dir");
            else System.setProperty("vibethema.data.dir", previous);
        }
    }

    private static void assertRevisions(
            CharmDataService service, Charm baseDesign, Charm baseReforging) {
        Charm design = assertRevisedCharm(service, baseDesign, "10m, 1wp, 10wxp");
        assertTrue(design.getFullText().contains("even greater depths of power"));
        assertTrue(design.getFullText().contains("well-stocked workshop"));
        assertTrue(design.getFullText().contains("without spending experience points"));
        assertTrue(design.getFullText().endsWith("per story."));
        Charm reforging = assertRevisedCharm(service, baseReforging, "10m, 1wp, 3wxp");
        assertTrue(reforging.getFullText().contains("including custom Evocations"));
        assertTrue(reforging.getFullText().contains("another currently active Evocation"));
        assertTrue(reforging.getFullText().endsWith("per story."));
    }

    private static Charm assertRevisedCharm(CharmDataService service, Charm base, String cost) {
        Charm listed = craftCharm(service, base.getName());
        Charm resolved = service.findCharmById(base.getId());
        assertEquals(base.getId(), listed.getId());
        assertEquals(CORE, resolved.getSourceId());
        assertEquals("Arms of the Chosen", resolved.getRulesRevisionSource());
        assertEquals(cost, listed.getCost());
        assertEquals(cost, resolved.getCost());
        assertEquals(resolved.getFullText(), listed.getFullText());
        var baseIds = new java.util.HashSet<String>();
        var revisedIds = new java.util.HashSet<String>();
        base.getPrerequisites().collectCharmIds(baseIds);
        resolved.getPrerequisites().collectCharmIds(revisedIds);
        assertEquals(baseIds, revisedIds);
        return resolved;
    }

    private static Charm craftCharm(CharmDataService service, String name) {
        var matches =
                service.loadCharmsForAbility("Craft", ExaltType.SOLAR).stream()
                        .filter(charm -> name.equals(charm.getName()))
                        .toList();
        assertEquals(1, matches.size(), name);
        return matches.getFirst();
    }

    private static void assertExportUsesRevisedRules(
            Path directory, CharacterData character, CharmDataService service) throws IOException {
        Path pdf = directory.resolve("owned-craft.pdf");
        new PdfExportService().exportCharmsToPdf(character, pdf.toFile(), service);
        try (var document = Loader.loadPDF(pdf.toFile())) {
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("10wxp"));
            assertTrue(text.contains("greater depths of power"));
        }
    }

    private static Path removeErrataPage(Path directory) throws IOException {
        Path pdf = directory.resolve("arms-without-errata.pdf");
        try (var source = Loader.loadPDF(ARMS_PDF.toFile());
                var copy = new PDDocument()) {
            for (int i = 0; i < 19; i++) copy.importPage(source.getPage(i));
            copy.addPage(new PDPage());
            copy.save(pdf.toFile());
        }
        return pdf;
    }
}
