package com.vibethema.service.pdf.arms;

import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.Charm;
import com.vibethema.model.mystic.CharmKind;
import com.vibethema.service.CharmErrata;
import com.vibethema.service.CharmJson;
import com.vibethema.service.DefinitionId;
import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.BookPdfImporter;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.PDFTextStripperByArea;

/** Imports the Solar Craft errata on printed page 19. */
public final class ArmsBookImporter implements BookPdfImporter {
    public static final String SOURCE_ID = "arms-of-the-chosen";
    private static final String TITLE = "Arms of the Chosen";
    private static final String CORE = SourceManifest.CORE_SOURCE_ID;
    private static final int ERRATA_PAGE = 20;
    private static final Set<String> CHARM_NAMES =
            Set.of("Design Beyond Limit", "Celestial Reforging Technique");
    private static final Pattern HEADING =
            Pattern.compile("(?m)^(Design Beyond Limit|Celestial Reforging Technique)\\h*$");
    private static final Pattern METADATA =
            Pattern.compile(
                    "(?s)^Cost:\\h*([^;\\r\\n]+);\\h*Mins:\\h*Craft\\h+(\\d+),\\h*Essence\\h+(\\d+)\\h*\\R"
                        + "Type:\\h*([^\\r\\n]+)\\RKeywords:\\h*([^\\r\\n]+)\\RDuration:\\h*([^\\r\\n]+)\\RPrerequisite"
                        + " Charms:\\h*(.+)$");

    @Override
    public String sourceId() {
        return SOURCE_ID;
    }

    @Override
    public String displayName() {
        return TITLE;
    }

    @Override
    public SourceManifest createManifest() {
        var manifest = new SourceManifest(SOURCE_ID, TITLE, "3e", "supplement");
        manifest.exaltTypes.add(ExaltType.SOLAR.name());
        return manifest;
    }

    @Override
    public List<String> requiredSources() {
        return List.of(CORE);
    }

    @Override
    public void validatePdf(PDDocument document) throws IOException {
        var title = new PDFTextStripper();
        title.setStartPage(2);
        title.setEndPage(5);
        if (document.getNumberOfPages() < ERRATA_PAGE
                || !title.getText(document)
                        .replaceAll("\\s+", "")
                        .toLowerCase(Locale.ROOT)
                        .contains("armsofthechosen")) {
            throw new IOException("Please select the " + TITLE + " PDF.");
        }
    }

    @Override
    public void extract(
            PDDocument document,
            Path output,
            Map<String, Path> dependencies,
            DoubleConsumer progress)
            throws IOException {
        progress.accept(0.2);
        var page = document.getPage(ERRATA_PAGE - 1);
        var box = page.getCropBox();
        float halfWidth = box.getWidth() / 2;
        // PDFBox region coordinates start at the top left, with the running header and folio
        // outside the body.
        var columns = new PDFTextStripperByArea();
        columns.setSortByPosition(true);
        columns.setParagraphStart("\n");
        columns.addRegion("left", new Rectangle2D.Float(0, 55, halfWidth, box.getHeight() - 110));
        columns.addRegion(
                "right", new Rectangle2D.Float(halfWidth, 55, halfWidth, box.getHeight() - 110));
        columns.extractRegions(page);
        if (!columns.getTextForRegion("left").contains("Craft (Errata)")) {
            throw new IOException("Could not find Craft (Errata) on printed page 19.");
        }

        Map<String, Charm> core = loadCoreCraft(dependencies.get(CORE));
        List<CharmErrata.Revision> revisions =
                parseRevisions(columns.getTextForRegion("right"), core);
        new CharmErrata(CORE, revisions).write(output);
    }

    private static Map<String, Charm> loadCoreCraft(Path core) throws IOException {
        var collection = new CharmJson().read(core.resolve("charms/solar/craft.json"));
        if (!CORE.equals(collection.sourceId)
                || collection.kind != CharmKind.EXALTED
                || collection.exaltType != ExaltType.SOLAR
                || !"Craft".equals(collection.ability)) {
            throw new IOException("Reimport the Core Book PDF to install its Solar Craft Charms.");
        }
        Map<String, Charm> result = new HashMap<>();
        for (Charm charm : collection.charms) result.put(charm.getName(), charm);
        return result;
    }

    private static List<CharmErrata.Revision> parseRevisions(String column, Map<String, Charm> core)
            throws IOException {
        var headings = HEADING.matcher(column);
        var names = new HashSet<String>();
        var revisions = new ArrayList<CharmErrata.Revision>();
        String name = null;
        int start = 0;
        while (headings.find()) {
            if (name != null)
                revisions.add(parseRevision(name, column.substring(start, headings.start()), core));
            name = headings.group(1);
            if (!names.add(name))
                throw new IOException("Duplicate Craft errata heading for " + name);
            start = headings.end();
        }
        if (!names.equals(CHARM_NAMES))
            throw new IOException("Expected both Craft errata Charms on printed page 19.");
        revisions.add(parseRevision(name, column.substring(start), core));
        return revisions;
    }

    private static CharmErrata.Revision parseRevision(
            String name, String block, Map<String, Charm> core) throws IOException {
        String[] sections = block.strip().split("\\R\\h*\\R+", 2);
        var metadata = METADATA.matcher(sections[0]);
        if (sections.length != 2 || !metadata.matches()) {
            throw new IOException("Incomplete Craft errata for " + name + " on printed page 19.");
        }
        Charm base = core.get(name);
        if (base == null || !coreId(name).equals(base.getId())) {
            throw new IOException(
                    "Reimport the Core Book PDF to install the Core definition for " + name + ".");
        }
        Set<String> printedPrerequisites = new HashSet<>();
        for (String prerequisite : metadata.group(7).replaceAll("\\s+", " ").split(",")) {
            Charm target = core.get(prerequisite.strip());
            if (target == null)
                throw new IOException(
                        "Missing Core prerequisite for " + name + ": " + prerequisite.strip());
            printedPrerequisites.add(target.getId());
        }
        Set<String> basePrerequisites = new HashSet<>();
        if (base.getPrerequisites() != null)
            base.getPrerequisites().collectCharmIds(basePrerequisites);
        List<String> keywords =
                metadata.group(5).strip().equals("None")
                        ? List.of()
                        : Arrays.stream(metadata.group(5).split(",")).map(String::strip).toList();
        if (base.getMinAbility() != Integer.parseInt(metadata.group(2))
                || base.getMinEssence() != Integer.parseInt(metadata.group(3))
                || !metadata.group(4).strip().equals(base.getType())
                || !keywords.equals(base.getKeywords())
                || !metadata.group(6).strip().equals(base.getDuration())
                || !printedPrerequisites.equals(basePrerequisites)) {
            throw new IOException(
                    "Craft errata metadata differs from the Core definition for " + name + ".");
        }
        return new CharmErrata.Revision(
                base.getId(), metadata.group(1).strip(), formatDescription(sections[1]));
    }

    private static String formatDescription(String text) {
        return Arrays.stream(text.strip().split("\\R\\h*\\R+"))
                // Keep the printed hyphen in well-stocked and join words hyphenated by line
                // wrapping.
                .map(paragraph ->
                        paragraph
                                .replaceAll("\\bwell-\\h*\\R\\h*(?=stocked\\b)", "well-")
                                .replaceAll("-\\h*\\R\\h*(?=[a-z])", "")
                                .replaceAll("\\s+", " ")
                                .strip())
                .collect(Collectors.joining("\n\n"));
    }

    @Override
    public void validateCatalog(Path sourceDirectory) throws IOException {
        var errata = CharmErrata.read(sourceDirectory);
        Set<String> expected =
                CHARM_NAMES.stream().map(ArmsBookImporter::coreId).collect(Collectors.toSet());
        Set<String> actual =
                errata.revisions().stream()
                        .map(CharmErrata.Revision::charmId)
                        .collect(Collectors.toSet());
        if (!CORE.equals(errata.targetSourceId()) || !expected.equals(actual)) {
            throw new IOException("Invalid Arms of the Chosen Craft errata targets.");
        }
    }

    private static String coreId(String name) {
        return DefinitionId.forCharm(CORE, CharmKind.EXALTED, ExaltType.SOLAR, name, "Craft");
    }
}
