package com.eai.integration.adapter.out.file;

import com.eai.integration.application.port.out.OrderFileStorage;
import com.eai.integration.domain.FileStage;
import com.eai.integration.receive.StorageProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
public class FileSystemOrderFileStorage implements OrderFileStorage {

    private static final String EXTENSION = ".xml";

    private static String directoryName(FileStage stage) {
        return stage.name().toLowerCase(Locale.ROOT);
    }

    private final Path baseDir;

    public FileSystemOrderFileStorage(StorageProperties properties) {
        this.baseDir = properties.baseDir();
        try {
            for (FileStage stage : FileStage.values()) {
                Files.createDirectories(baseDir.resolve(directoryName(stage)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String saveToInbox(byte[] content) {
        String fileId = UUID.randomUUID().toString();
        Path target = path(FileStage.INBOX, fileId);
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

    @Override
    public void move(String fileId, FileStage from, FileStage to) {
        try {
            Files.move(path(from, fileId), path(to, fileId), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(FileStage stage, String fileId) {
        try {
            Files.deleteIfExists(path(stage, fileId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public List<String> list(FileStage stage) {
        List<ListedFile> listed = new ArrayList<>();
        try (Stream<Path> files = Files.list(baseDir.resolve(directoryName(stage)))) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.endsWith(EXTENSION)) {
                    continue;
                }
                try {
                    BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
                    if (attributes.isRegularFile()) {
                        listed.add(new ListedFile(name.substring(0, name.length() - EXTENSION.length()), attributes.lastModifiedTime()));
                    }
                } catch (NoSuchFileException e) {
                    continue;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return listed.stream()
                .sorted(Comparator.comparing(ListedFile::modified).thenComparing(ListedFile::fileId))
                .map(ListedFile::fileId)
                .toList();
    }

    private record ListedFile(String fileId, FileTime modified) {
    }

    @Override
    public Path path(FileStage stage, String fileId) {
        return baseDir.resolve(directoryName(stage)).resolve(fileId + EXTENSION);
    }
}
