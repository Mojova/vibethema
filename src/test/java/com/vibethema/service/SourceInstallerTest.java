package com.vibethema.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceInstallerTest {
    @TempDir Path directory;

    @Test
    void aLateFailureLeavesTheInstalledSourceIntact() throws IOException {
        Path destination = directory.resolve("core");
        ImportContext context = new ImportContext(SourceManifest.coreBook(), destination);
        SourceInstaller.install(
                context, staging -> Files.writeString(staging.resolve("charms.json"), "original"));
        byte[] originalManifest = Files.readAllBytes(destination.resolve("manifest.json"));
        SourceManifest replacement = SourceManifest.coreBook();
        replacement.displayName = "Replacement";

        assertThrows(
                IOException.class,
                () ->
                        SourceInstaller.install(
                                new ImportContext(replacement, destination),
                                staging -> {
                                    Files.writeString(
                                            staging.resolve("charms.json"), "replacement");
                                    Path unarmed =
                                            Files.createDirectory(staging.resolve("unarmed.json"));
                                    Files.writeString(unarmed, "{}");
                                }));

        assertEquals("original", Files.readString(destination.resolve("charms.json")));
        assertArrayEquals(
                originalManifest, Files.readAllBytes(destination.resolve("manifest.json")));
    }

    @Test
    void aFailedFirstImportPublishesNothing() {
        Path destination = directory.resolve("core");
        ImportContext context = new ImportContext(SourceManifest.coreBook(), destination);
        assertThrows(
                IOException.class,
                () ->
                        SourceInstaller.install(
                                context,
                                staging -> {
                                    Files.writeString(staging.resolve("charms.json"), "partial");
                                    throw new IOException("Incomplete extraction");
                                }));

        assertFalse(Files.exists(destination));
    }

    @Test
    void reimportReplacesFilesAndRejectsAnOverlappingWriter() throws IOException {
        Path destination = directory.resolve("core");
        ImportContext context = new ImportContext(SourceManifest.coreBook(), destination);
        SourceInstaller.install(
                context, staging -> Files.writeString(staging.resolve("obsolete.json"), "old"));

        SourceInstaller.install(
                context,
                staging -> {
                    assertTrue(Files.exists(destination.resolve("obsolete.json")));
                    assertFalse(Files.exists(staging.resolve("manifest.json")));
                    assertThrows(
                            IOException.class,
                            () ->
                                    SourceInstaller.install(
                                            context, ignored -> fail("Concurrent writer ran")));
                    Files.writeString(staging.resolve("current.json"), "new");
                });

        assertFalse(Files.exists(destination.resolve("obsolete.json")));
        assertEquals("new", Files.readString(destination.resolve("current.json")));
        assertEquals(context.sourceId(), SourceManifest.readFrom(destination).sourceId);
    }

    @Test
    void retryRestoresASourceLeftInBackupByAnInterruptedPublish() throws IOException {
        Path destination = directory.resolve("core");
        ImportContext context = new ImportContext(SourceManifest.coreBook(), destination);
        SourceInstaller.install(
                context, staging -> Files.writeString(staging.resolve("charms.json"), "original"));
        Path backup =
                directory
                        .resolve(SourceInstaller.WORK_DIRECTORY)
                        .resolve("core")
                        .resolve("previous");
        Files.move(destination, backup);

        assertThrows(
                IOException.class,
                () ->
                        SourceInstaller.install(
                                context,
                                staging -> {
                                    assertTrue(
                                            Files.isRegularFile(
                                                    destination.resolve("manifest.json")));
                                    throw new IOException("Retry failed");
                                }));
        assertEquals("original", Files.readString(destination.resolve("charms.json")));
        assertFalse(Files.exists(backup));
    }
}
