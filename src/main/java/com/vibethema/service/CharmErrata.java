package com.vibethema.service;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

/** Published revisions to the rules text and activation cost of existing Charms. */
public record CharmErrata(String targetSourceId, List<Revision> revisions) {
    public static final String FILE = "errata/charms.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public record Revision(String charmId, String cost, String description) {}

    public static CharmErrata read(Path source) throws IOException {
        Path file = source.resolve(FILE);
        try (var reader = Files.newBufferedReader(file)) {
            CharmErrata errata = GSON.fromJson(reader, CharmErrata.class);
            if (errata == null) throw new IOException("Missing Charm errata in " + file);
            errata.validate();
            return errata;
        } catch (JsonParseException e) {
            throw new IOException("Invalid Charm errata in " + file, e);
        }
    }

    public void write(Path source) throws IOException {
        validate();
        Path file = source.resolve(FILE);
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(this));
    }

    private void validate() throws IOException {
        if (blank(targetSourceId) || revisions == null || revisions.isEmpty()) {
            throw new IOException("Charm errata needs a target source and revisions.");
        }
        var ids = new HashSet<String>();
        for (Revision revision : revisions) {
            if (revision == null
                    || blank(revision.charmId())
                    || blank(revision.cost())
                    || blank(revision.description())
                    || !ids.add(revision.charmId())) {
                throw new IOException("Incomplete or duplicate Charm errata revision.");
            }
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
