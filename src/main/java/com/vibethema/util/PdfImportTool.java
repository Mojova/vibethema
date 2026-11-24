package com.vibethema.util;

import com.vibethema.service.CharmErrata;
import com.vibethema.service.PathService;
import com.vibethema.service.PdfExtractor;
import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.PdfBookRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/**
 * CLI utility to run the PDF extraction process and inspect the results. Usage: mvn compile
 * exec:java -Dexec.mainClass="com.vibethema.util.PdfImportTool" -Dexec.args="<pdf-path> <source-id>
 * <output-root>"
 */
public class PdfImportTool {

    public static void main(String[] args) {
        if (args.length != 1 && args.length != 3) {
            System.err.println("Usage: PdfImportTool <pdf-path> [<source-id> <output-root>]");
            System.exit(1);
        }

        Path pdfFile = Paths.get(args[0]);
        String sourceId = args.length > 1 ? args[1] : SourceManifest.CORE_SOURCE_ID;
        PdfBookRegistry registry = PdfBookRegistry.standard();
        if (registry.find(sourceId).isEmpty()) {
            System.err.println("Unsupported PDF source ID: " + sourceId);
            System.err.println(
                    "Supported sources: "
                            + String.join(
                                    ", ",
                                    registry.importers().stream().map(i -> i.sourceId()).toList()));
            System.exit(1);
        }
        if (!Files.isRegularFile(pdfFile)) {
            System.err.println("Error: PDF file not found at " + pdfFile);
            System.exit(1);
        }
        Path sourcesRoot =
                args.length > 1 ? Paths.get(args[2]) : PathService.getOfficialSourcesPath();
        Path outputDir = sourcesRoot.resolve(sourceId);
        System.out.println("Using source directory: " + outputDir);

        System.out.println("Starting extraction from: " + pdfFile.toAbsolutePath());

        try {
            new PdfExtractor(registry)
                    .importBook(
                            pdfFile,
                            sourceId,
                            sourcesRoot,
                            progress -> System.out.printf("Progress: %.1f%%\r", progress * 100));
            System.out.println("\nExtraction Complete!");

            inspectResults(outputDir);

        } catch (IOException e) {
            System.err.println("\nError during extraction: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void inspectResults(Path dataPath) {
        System.out.println("\n--- Post-Import Inspection ---");
        System.out.println("Data Path: " + dataPath);

        if (Files.isRegularFile(dataPath.resolve(CharmErrata.FILE))) {
            try {
                System.out.printf(
                        "Charm errata: %d revisions%n",
                        CharmErrata.read(dataPath).revisions().size());
            } catch (IOException e) {
                System.err.println("Could not read Charm errata: " + e.getMessage());
            }
        }

        System.out.println("\n[Charms]");
        Path charmsPath = dataPath.resolve("charms");
        if (Files.exists(charmsPath)) {
            try (Stream<Path> files = Files.walk(charmsPath)) {
                files.filter(Files::isRegularFile)
                        .filter(f -> f.toString().endsWith(".json"))
                        .forEach(f -> {
                            try {
                                String collection =
                                        f.getFileName().toString().equals("keywords.json")
                                                ? "keywords"
                                                : "charms";
                                long count = countEntriesInFile(f, collection);
                                String label =
                                        count == 1
                                                ? collection.substring(0, collection.length() - 1)
                                                : collection;
                                System.out.printf(
                                        "  - %-20s: %d %s\n",
                                        charmsPath.relativize(f), count, label);
                            } catch (IOException e) {
                                System.err.println("Error reading " + f.getFileName());
                            }
                        });
            } catch (IOException e) {
                System.err.println("Could not list charms directory.");
            }
        } else {
            System.out.println("  No charms directory found.");
        }

        System.out.println("\n[Spells]");
        Path spellsPath = dataPath.resolve("spells");
        if (Files.exists(spellsPath)) {
            try (Stream<Path> files = Files.list(spellsPath)) {
                files.filter(f -> f.toString().endsWith(".json"))
                        .forEach(f -> System.out.println("  - " + f.getFileName()));
            } catch (IOException e) {
                System.err.println("Could not list spells directory.");
            }
        } else {
            System.out.println("  No spells directory found.");
        }

        System.out.println("\n[Equipment]");
        Path equipPath = dataPath.resolve("equipment");
        if (Files.exists(equipPath)) {
            try (Stream<Path> files = Files.list(equipPath)) {
                files.filter(f -> f.toString().endsWith(".json"))
                        .forEach(f -> System.out.println("  - " + f.getFileName()));
            } catch (IOException e) {
                System.err.println("Could not list equipment directory.");
            }
        } else {
            System.out.println("  No equipment directory found.");
        }

        System.out.println("\n--- Inspection Finished ---");
    }

    private static long countEntriesInFile(Path file, String collection) throws IOException {
        var json = com.google.gson.JsonParser.parseString(Files.readString(file));
        if ("keywords".equals(collection) && json.isJsonArray())
            return json.getAsJsonArray().size();
        return json.isJsonObject() && json.getAsJsonObject().has(collection)
                ? json.getAsJsonObject().getAsJsonArray(collection).size()
                : 0;
    }
}
