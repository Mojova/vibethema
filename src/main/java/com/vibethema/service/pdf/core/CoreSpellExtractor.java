package com.vibethema.service.pdf.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.DefinitionId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class CoreSpellExtractor {
    public static final String VERSION = "0.2.0";
    private static final Pattern PAGE_FURNITURE =
            Pattern.compile(
                    "(?im)^\\h*(?:C\\h*H\\h*A\\h*P\\h*T\\h*E\\h*R\\h+[78]"
                            + "|M\\h*A\\h*R\\h*T\\h*I\\h*A\\h*L"
                            + "\\h+A\\h*R\\h*T\\h*S\\h+A\\h*N\\h*D"
                            + "\\h+S\\h*O\\h*R\\h*C\\h*E\\h*R\\h*Y"
                            + "|E\\h*X\\h*3|[0-9]{3})\\h*$\\R?");
    private static final Pattern SORCERY_COST =
            Pattern.compile("(?i)^(?:[0-9]+\\s*sm\\b|ritual\\b)");

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private Path overrideOutputPath;
    private String sourceId = "exalted-3e-core";

    private record SpellEntry(
            String id,
            String sourceId,
            List<String> exaltTypes,
            String name,
            String circle,
            String cost,
            List<String> keywords,
            String duration,
            String description) {}

    public void setOverrideOutputPath(Path path) {
        this.overrideOutputPath = path;
    }

    public void setSourceId(String sourceId) {
        this.sourceId = sourceId;
    }

    public void extractAndSave(String text, String suffix) throws IOException {
        saveSpells(parseSpells(text), suffix);
    }

    private Map<String, List<SpellEntry>> parseSpells(String text) throws IOException {
        List<String> lines =
                PAGE_FURNITURE
                        .matcher(text)
                        .replaceAll("")
                        .replaceAll("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]", "")
                        .lines()
                        .toList();
        Map<String, List<SpellEntry>> spellsByCircle = new LinkedHashMap<>();
        String circle = null;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.startsWith("Sorcerous Workings")) break;
            String nextCircle = circleHeading(line);
            if (nextCircle != null) {
                circle = nextCircle;
            } else if (circle != null && startsSpell(lines, i)) {
                int end = i + 2;
                while (end < lines.size() && !endsSpell(lines, end)) end++;
                SpellEntry spell = parseSpell(lines.subList(i, end), circle);
                spellsByCircle.computeIfAbsent(circle, key -> new ArrayList<>()).add(spell);
                i = end - 1;
            }
        }
        return spellsByCircle;
    }

    private SpellEntry parseSpell(List<String> lines, String circle) throws IOException {
        String name = lines.getFirst().strip();
        String cost = valueAfter(lines.get(1), "Cost:");
        String keywords = null;
        String duration = null;
        int descriptionStart = 2;
        for (; descriptionStart < lines.size(); descriptionStart++) {
            String line = lines.get(descriptionStart).strip();
            if (line.startsWith("Keywords:")) {
                keywords = valueAfter(line, "Keywords:");
            } else if (line.startsWith("Duration:")) {
                duration = valueAfter(line, "Duration:");
            } else if (!line.isEmpty()) {
                break;
            }
        }
        if (keywords == null || duration == null || duration.isBlank()) {
            throw new IOException("Missing Core spell metadata for " + name);
        }
        String description =
                String.join("\n", lines.subList(descriptionStart, lines.size())).strip();
        if (description.isEmpty())
            throw new IOException("Missing Core spell description for " + name);
        List<String> parsedKeywords =
                keywords.equalsIgnoreCase("None")
                        ? List.of()
                        : Arrays.stream(keywords.split(","))
                                .map(String::strip)
                                .filter(k -> !k.isEmpty())
                                .toList();
        return new SpellEntry(
                DefinitionId.forSpell(sourceId, name, circle),
                sourceId,
                List.of("SOLAR"),
                name,
                circle,
                cost,
                parsedKeywords,
                duration,
                description);
    }

    private static boolean startsSpell(List<String> lines, int index) {
        if (index + 1 >= lines.size() || lines.get(index).isBlank()) return false;
        String next = lines.get(index + 1).strip();
        return next.startsWith("Cost:") && SORCERY_COST.matcher(valueAfter(next, "Cost:")).find();
    }

    private static boolean endsSpell(List<String> lines, int index) {
        String line = lines.get(index).strip();
        return circleHeading(line) != null
                || line.startsWith("Sorcerous Workings")
                || startsSpell(lines, index);
    }

    private static String circleHeading(String line) {
        return switch (line) {
            case "Terrestrial Circle Spells" -> "TERRESTRIAL";
            case "Celestial Circle Spells" -> "CELESTIAL";
            case "Solar Circle Spells" -> "SOLAR";
            default -> null;
        };
    }

    private static String valueAfter(String line, String label) {
        return line.strip().substring(label.length()).strip();
    }

    private void saveSpells(Map<String, List<SpellEntry>> spellsByCircle, String suffix)
            throws IOException {
        Path outDir =
                overrideOutputPath != null
                        ? overrideOutputPath.resolve("spells")
                        : CharmDataService.getUserSpellsPath();
        Files.createDirectories(outDir);
        for (var entry : spellsByCircle.entrySet()) {
            String circle = entry.getKey();
            Path path = outDir.resolve(circle.toLowerCase(Locale.ROOT) + suffix + ".json");
            Map<String, Object> wrapper = new LinkedHashMap<>();
            wrapper.put("version", VERSION);
            wrapper.put("sourceId", sourceId);
            wrapper.put("circle", circle);
            wrapper.put("spells", entry.getValue());
            Files.writeString(path, gson.toJson(wrapper));
        }
    }
}
