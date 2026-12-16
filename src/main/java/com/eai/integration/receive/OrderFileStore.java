package com.eai.integration.receive;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
public class OrderFileStore {

    public enum Stage {
        INBOX, PROCESSING, DONE, ERROR;

        String directoryName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final String EXTENSION = ".xml";

    private final Path baseDir;

    public OrderFileStore(StorageProperties properties) {
        this.baseDir = properties.baseDir();
        try {
            for (Stage stage : Stage.values()) {
                Files.createDirectories(baseDir.resolve(stage.directoryName()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String saveToInbox(byte[] content) {
        String fileId = UUID.randomUUID().toString();
        Path target = path(Stage.INBOX, fileId);
        Path temp = target.resolveSibling(fileId + ".tmp");
        try {
            Files.write(temp, content);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            deleteQuietly(temp, e);
            throw new UncheckedIOException(e);
        }
        return fileId;
    }

    private void deleteQuietly(Path temp, IOException cause) {
        try {
            Files.deleteIfExists(temp);
        } catch (IOException suppressed) {
            cause.addSuppressed(suppressed);
        }
    }

    public void move(String fileId, Stage from, Stage to) {
        try {
            Files.move(path(from, fileId), path(to, fileId), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void delete(Stage stage, String fileId) {
        try {
            Files.deleteIfExists(path(stage, fileId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<String> list(Stage stage) {
        try (Stream<Path> files = Files.list(baseDir.resolve(stage.directoryName()))) {
            return files
                    .filter(file -> file.getFileName().toString().endsWith(EXTENSION))
                    .sorted(Comparator.comparing(OrderFileStore::lastModified))
                    .map(file -> file.getFileName().toString().replace(EXTENSION, ""))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FileTime lastModified(Path file) {
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Path path(Stage stage, String fileId) {
        return baseDir.resolve(stage.directoryName()).resolve(fileId + EXTENSION);
    }
}
