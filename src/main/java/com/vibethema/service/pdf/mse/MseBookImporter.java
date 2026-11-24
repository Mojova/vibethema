package com.vibethema.service.pdf.mse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.vibethema.model.ExaltType;
import com.vibethema.model.mystic.Keyword;
import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.BookPdfImporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

public final class MseBookImporter implements BookPdfImporter {
    public static final String SOURCE_ID = "miracles-of-the-solar-exalted";
    private static final String TITLE = "Miracles of the Solar Exalted";
    private static final int TITLE_HEADER_PAGE = 3;
    private static final int KEYWORD_PAGE = 6; // Printed page 5.
    private static final String KEYWORDS_FILE = "charms/keywords.json";
    private static final String APOCRYPHAL = "Apocryphal";
    private static final Pattern APOCRYPHAL_DEFINITION =
            Pattern.compile(
                    "(?ms)^\\h*New\\h+Keyword:\\h*Apocryphal:\\h*(.+?)\\R"
                            + "\\h*On\\h+the\\h+Apocryphal\\h+Keyword\\h*$");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final TypeToken<List<Keyword>> KEYWORD_LIST = new TypeToken<>() {};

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
        SourceManifest manifest = new SourceManifest(SOURCE_ID, TITLE, "3e", "supplement");
        manifest.exaltTypes.add(ExaltType.SOLAR.name());
        return manifest;
    }

    @Override
    public List<String> requiredSources() {
        return List.of(SourceManifest.CORE_SOURCE_ID);
    }

    @Override
    public void validatePdf(PDDocument document) throws IOException {
        if (document.getNumberOfPages() < MseCharmPages.LAST_PDF_PAGE
                || !compact(readPage(document, TITLE_HEADER_PAGE)).contains(compact(TITLE))) {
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
        progress.accept(0.15);
        extractKeyword(document, output);
        progress.accept(0.35);
        MseCharmExtractor.extract(
                document, dependencies.get(SourceManifest.CORE_SOURCE_ID), output);
    }

    static void extractKeyword(PDDocument document, Path output) throws IOException {
        var match = APOCRYPHAL_DEFINITION.matcher(readPage(document, KEYWORD_PAGE));
        String description =
                match.find()
                        ? match.group(1)
                                .replaceAll("[-\\u00AD]\\h*\\R\\h*(?=[a-z])", "")
                                .replaceAll("\\s+", " ")
                                .strip()
                        : "";
        if (description.isBlank()) {
            throw new IOException("Could not find the Apocryphal keyword definition on page 5.");
        }

        Keyword keyword = new Keyword();
        keyword.setName(APOCRYPHAL);
        keyword.setDescription(description);
        Path keywords = output.resolve(KEYWORDS_FILE);
        Files.createDirectories(keywords.getParent());
        Files.writeString(keywords, GSON.toJson(List.of(keyword)));
    }

    @Override
    public void validateCatalog(Path sourceDirectory) throws IOException {
        try (var reader = Files.newBufferedReader(sourceDirectory.resolve(KEYWORDS_FILE))) {
            List<Keyword> keywords = GSON.fromJson(reader, KEYWORD_LIST);
            if (keywords != null && keywords.stream().anyMatch(MseBookImporter::isApocryphal)) {
                MseCharmExtractor.validateCatalog(sourceDirectory);
                return;
            }
        } catch (JsonParseException e) {
            throw new IOException("Invalid keyword catalog for " + TITLE + ".", e);
        }
        throw new IOException("The keyword catalog for " + TITLE + " needs an Apocryphal entry.");
    }

    private static boolean isApocryphal(Keyword keyword) {
        return keyword != null
                && APOCRYPHAL.equals(keyword.getName())
                && keyword.getDescription() != null
                && !keyword.getDescription().isBlank();
    }

    private static String readPage(PDDocument document, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(document);
    }

    private static String compact(String text) {
        return text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}
