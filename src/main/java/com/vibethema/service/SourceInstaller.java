package com.vibethema.service;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Publishes a complete official source, with one writer per destination. */
final class SourceInstaller {
    static final String WORK_DIRECTORY = ".imports";
    private static final Logger logger = LoggerFactory.getLogger(SourceInstaller.class);
    private static final Set<Path> ACTIVE_IMPORTS = ConcurrentHashMap.newKeySet();

    @FunctionalInterface
    interface Extract {
        void into(Path stagingDirectory) throws IOException;
    }

    static void install(ImportContext context, Extract extract) throws IOException {
        Path destination = context.sourceDirectory().toAbsolutePath().normalize();
        Path parent = destination.getParent();
        if (parent == null || destination.getFileName().toString().equals(WORK_DIRECTORY)) {
            throw new IOException("Invalid import destination: " + destination);
        }
        Path work =
                Files.createDirectories(
                                parent.resolve(WORK_DIRECTORY).resolve(destination.getFileName()))
                        .toRealPath();
        if (!ACTIVE_IMPORTS.add(work)) throw alreadyRunning(destination);
        try {
            installLocked(context, extract, destination, work);
        } finally {
            ACTIVE_IMPORTS.remove(work);
        }
    }

    private static void installLocked(
            ImportContext context, Extract extract, Path destination, Path work)
            throws IOException {
        Path previous = work.resolve("previous");
        try (FileChannel channel = FileChannel.open(work.resolve("install.lock"), CREATE, WRITE);
                FileLock lock = acquireLock(channel, destination)) {
            if (Files.notExists(destination, LinkOption.NOFOLLOW_LINKS) && Files.exists(previous)) {
                // Recover an import interrupted between moving out the old source and publishing.
                Files.move(previous, destination, ATOMIC_MOVE);
            }
            if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isDirectory(destination, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Import destination is not a directory: " + destination);
            }
            // A previous successful import may have been interrupted during cleanup.
            deleteTree(previous);

            Path staging = work.resolve("staging");
            deleteTree(staging);
            Files.createDirectory(staging);
            try {
                extract.into(staging);
                context.manifest().writeTo(staging);
                publish(staging, destination, previous);
            } finally {
                cleanUp(staging);
            }
            cleanUp(previous);
        }
    }

    private static FileLock acquireLock(FileChannel channel, Path destination) throws IOException {
        FileLock lock = channel.tryLock();
        if (lock == null) throw alreadyRunning(destination);
        return lock;
    }

    private static IOException alreadyRunning(Path destination) {
        return new IOException("An import is already running for " + destination);
    }

    private static void publish(Path staging, Path destination, Path previous) throws IOException {
        boolean hadPrevious = Files.exists(destination);
        if (hadPrevious) Files.move(destination, previous, ATOMIC_MOVE);
        try {
            Files.move(staging, destination, ATOMIC_MOVE);
        } catch (IOException failure) {
            if (hadPrevious) {
                try {
                    Files.move(previous, destination, ATOMIC_MOVE);
                } catch (IOException restoreFailure) {
                    failure.addSuppressed(restoreFailure);
                }
            }
            throw failure;
        }
    }

    private static void cleanUp(Path directory) {
        try {
            deleteTree(directory);
        } catch (IOException e) {
            logger.warn("Could not clean up import directory {}", directory, e);
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            try (var children = Files.newDirectoryStream(path)) {
                for (Path child : children) deleteTree(child);
            }
        }
        Files.deleteIfExists(path);
    }

    private SourceInstaller() {}
}
