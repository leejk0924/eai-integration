package com.eai.integration.adapter.out.file;

import static org.assertj.core.api.Assertions.assertThat;

import com.eai.integration.config.StorageProperties;
import com.eai.integration.domain.FileStage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSystemOrderFileStorageTest {

    @TempDir
    Path baseDir;

    FileSystemOrderFileStorage store;

    @BeforeEach
    void setUp() {
        store = new FileSystemOrderFileStorage(new StorageProperties(baseDir));
    }

    private void put(String stage, String name, long modifiedMillis) throws Exception {
        Path file = baseDir.resolve(stage).resolve(name);
        Files.write(file, "<ITEM/>".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(file, FileTime.fromMillis(modifiedMillis));
    }

    @Test
    void 목록은_오래된_순서로_돌려주고_tmp와_디렉터리는_무시한다() throws Exception {
        put("inbox", "newest.xml", 3000);
        put("inbox", "oldest.xml", 1000);
        put("inbox", "middle.xml", 2000);
        put("inbox", "c.xml.tmp", 500);
        Files.createDirectory(baseDir.resolve("inbox").resolve("dir.xml"));

        assertThat(store.list(FileStage.INBOX)).containsExactly("oldest", "middle", "newest");
    }

    @Test
    void 확장자는_마지막_것만_제거한다() throws Exception {
        put("inbox", "a.xml.xml", 1000);

        assertThat(store.list(FileStage.INBOX)).containsExactly("a.xml");
    }

    @Test
    void 목록_조회_중_사라진_파일은_건너뛴다() throws Exception {
        put("inbox", "a.xml", 1000);
        Files.createSymbolicLink(baseDir.resolve("inbox").resolve("gone.xml"), baseDir.resolve("missing-target"));

        assertThat(store.list(FileStage.INBOX)).containsExactly("a");
    }
}
