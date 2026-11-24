package com.vibethema.service.pdf.mse;

import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.CharmKind;
import com.vibethema.model.mystic.SolarCharm;
import com.vibethema.model.traits.Ability;
import com.vibethema.service.CharmCollection;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.CharmJson;
import com.vibethema.service.DefinitionId;
import com.vibethema.service.pdf.mse.MseCharmPages.Line;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;

final class MseCharmExtractor {
    private static final int CHARM_COUNT = 83;
    private static final Pattern FIELD =
            Pattern.compile(
                    "(Cost|Mins|Type|Keywords|Duration|Prerequisite Charms|Prerequisites):\\s*");
    private static final Pattern MINIMUM = Pattern.compile("([A-Za-z]+):?\\s+([0-9]+)");
    private static final Pattern REPURCHASE =
            Pattern.compile(
                    "\\b(?:A repurchase of this Charm|An Essence ([0-9]+)\\+ repurchase)\\b");

    private record Block(String ability, List<Line> lines) {}

    private record Entry(
            SolarCharm charm,
            int page,
            String prerequisite,
            Line prerequisiteLine,
            List<Line> body) {}

    private MseCharmExtractor() {}

    static void extract(PDDocument document, Path core, Path output) throws IOException {
        List<Entry> entries = new ArrayList<>();
        var collections = new LinkedHashMap<String, CharmCollection>();
        var charmIds = new HashSet<String>();
        for (Block block : findBlocks(MseCharmPages.read(document))) {
            Entry entry = parse(block);
            SolarCharm charm = entry.charm();
            if (!charmIds.add(charm.getId())) {
                throw new IOException(
                        "Duplicate Charm " + charm.getName() + " on page " + entry.page());
            }
            collections
                    .computeIfAbsent(charm.getAbility(), MseCharmExtractor::collection)
                    .charms
                    .add(charm);
            entries.add(entry);
        }
        requireCharmCount(entries.size());

        var resolver = new MseCharmPrerequisites(core, entries.stream().map(Entry::charm).toList());
        for (Entry entry : entries) {
            try {
                var prerequisite =
                        resolver.resolve(
                                entry.prerequisite(),
                                entry.prerequisiteLine(),
                                entry.body(),
                                entry.charm());
                entry.charm().setPrerequisites(prerequisite.rule());
                String description =
                        MseCharmDescription.format(
                                entry.body()
                                        .subList(
                                                prerequisite.continuationLines(),
                                                entry.body().size()));
                if (description.isBlank()) throw new IOException("Missing rules text");
                entry.charm().setFullText(description);
                Matcher repurchase = REPURCHASE.matcher(description);
                if (repurchase.find()) {
                    String essence = repurchase.group(1);
                    entry.charm()
                            .setRepurchaseEssence(
                                    essence == null
                                            ? entry.charm().getMinEssence()
                                            : Integer.parseInt(essence));
                }
            } catch (IOException e) {
                throw new IOException(
                        entry.charm().getName() + " (page " + entry.page() + "): " + e.getMessage(),
                        e);
            }
        }

        var codec = new CharmJson();
        Path root = output.resolve("charms");
        CharmDataService.exportSchema(root);
        for (CharmCollection collection : collections.values()) {
            codec.write(
                    root.resolve("solar")
                            .resolve(collection.ability.toLowerCase(Locale.ROOT) + ".json"),
                    collection);
        }
    }

    private static List<Block> findBlocks(List<Line> lines) {
        List<Block> blocks = new ArrayList<>();
        String ability = null;
        Block current = null;
        boolean started = false;
        boolean commentary = false;
        for (Line line : lines) {
            String text = line.text();
            if (!started) {
                started = line.isHeading() && text.equals("New Solar Charms");
                continue;
            }
            if (line.isHeading()) {
                current = null;
                if (text.startsWith("As the Tale of Exalted Continues")) break;
                Ability heading = Ability.fromString(text);
                if (heading != null) ability = heading.getDisplayName();
                if (text.equals("???")) ability = SolarCharm.SPECIAL_GROUP;
            } else if (line.isTitle() && !text.startsWith("(")) {
                current = new Block(ability, new ArrayList<>());
                blocks.add(current);
                commentary = false;
            } else if (line.isCommentary()
                    || text.startsWith("Backer:")
                    || text.startsWith("Disclaimer:")) {
                commentary = true;
            }
            if (current != null && !commentary) current.lines().add(line);
        }
        return blocks;
    }

    private static Entry parse(Block block) throws IOException {
        List<Line> lines = block.lines();
        int i = 0;
        List<String> title = new ArrayList<>();
        while (i < lines.size() && lines.get(i).isTitle()) title.add(lines.get(i++).text());
        String name = String.join(" ", title);
        int page = lines.getFirst().page();
        if (block.ability() == null) throw new IOException("Missing Ability for " + name);

        StringBuilder metadata = new StringBuilder();
        while (i < lines.size()) {
            String line = lines.get(i++).text();
            metadata.append(line).append(' ');
            if (line.startsWith("Prerequisite")) break;
        }
        Map<String, String> fields = parseFields(metadata.toString());
        if (!fields.keySet()
                .containsAll(
                        List.of("Cost", "Mins", "Type", "Keywords", "Duration", "Prerequisites"))) {
            throw new IOException("Incomplete Charm metadata for " + name + " on page " + page);
        }

        SolarCharm charm = new SolarCharm();
        charm.setName(name);
        charm.setAbility(block.ability());
        charm.setSourceId(MseBookImporter.SOURCE_ID);
        charm.setId(
                DefinitionId.forCharm(
                        MseBookImporter.SOURCE_ID,
                        CharmKind.EXALTED,
                        ExaltType.SOLAR,
                        name,
                        block.ability()));
        charm.setCost(fields.get("Cost"));
        charm.setType(fields.get("Type"));
        String keywords = fields.get("Keywords");
        charm.setKeywords(
                keywords.equalsIgnoreCase("None")
                        ? List.of()
                        : Arrays.stream(keywords.split(",")).map(String::strip).toList());
        charm.setDuration(fields.get("Duration"));
        parseMinimums(charm, fields.get("Mins"));
        return new Entry(
                charm,
                page,
                fields.get("Prerequisites"),
                lines.get(i - 1),
                lines.subList(i, lines.size()));
    }

    private static Map<String, String> parseFields(String text) {
        var fields = new LinkedHashMap<String, String>();
        Matcher matcher = FIELD.matcher(text);
        String label = null;
        int start = 0;
        while (matcher.find()) {
            if (label != null) fields.put(label, trimField(text.substring(start, matcher.start())));
            label =
                    matcher.group(1).startsWith("Prerequisite")
                            ? "Prerequisites"
                            : matcher.group(1);
            start = matcher.end();
        }
        if (label != null) fields.put(label, text.substring(start).strip());
        return fields;
    }

    private static String trimField(String text) {
        return text.replaceFirst("[,;]\\s*$", "").strip();
    }

    private static void parseMinimums(SolarCharm charm, String text) throws IOException {
        var secondary = new LinkedHashMap<String, Integer>();
        for (String token : text.split(",")) {
            Matcher matcher = MINIMUM.matcher(token.strip());
            if (!matcher.matches())
                throw new IOException("Invalid minimum for " + charm.getName() + ": " + token);
            String trait = matcher.group(1);
            int dots = Integer.parseInt(matcher.group(2));
            if (trait.equals("Essence")) charm.setMinEssence(dots);
            else if (trait.equals(charm.getAbility())) charm.setMinAbility(dots);
            else if (Ability.fromString(trait) != null) secondary.put(trait, dots);
            else
                throw new IOException(
                        "Unknown Ability in minimums for " + charm.getName() + ": " + trait);
        }
        if (charm.getMinEssence() == 0 || (charm.getMinAbility() == 0 && !charm.isSpecial())) {
            throw new IOException("Missing minimums for " + charm.getName());
        }
        if (!secondary.isEmpty()) charm.setAdditionalAbilityMinimums(secondary);
        charm.setStorytellerApprovalRequired(charm.isSpecial());
    }

    private static CharmCollection collection(String ability) {
        var collection = new CharmCollection();
        collection.sourceId = MseBookImporter.SOURCE_ID;
        collection.kind = CharmKind.EXALTED;
        collection.exaltType = ExaltType.SOLAR;
        collection.ability = ability;
        return collection;
    }

    static void validateCatalog(Path source) throws IOException {
        var codec = new CharmJson();
        var ids = new HashSet<String>();
        try (var files = Files.list(source.resolve("charms/solar"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                CharmCollection collection = codec.read(file);
                if (!MseBookImporter.SOURCE_ID.equals(collection.sourceId)
                        || collection.kind != CharmKind.EXALTED
                        || collection.exaltType != ExaltType.SOLAR) {
                    throw new IOException(
                            "Invalid Miracles Charm collection " + file.getFileName());
                }
                for (var charm : collection.charms) {
                    if (!ids.add(charm.getId())
                            || charm.getFullText() == null
                            || charm.getFullText().isBlank()) {
                        throw new IOException(
                                "Invalid or duplicate Miracles Charm " + charm.getName());
                    }
                }
            }
        }
        requireCharmCount(ids.size());
    }

    private static void requireCharmCount(int count) throws IOException {
        if (count != CHARM_COUNT) {
            throw new IOException(
                    "Expected " + CHARM_COUNT + " Miracles Charms, found " + count + ".");
        }
    }
}
