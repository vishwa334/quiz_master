package com.project.quizmasterbackend.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalDiskStorageServiceTest {

    @TempDir
    Path dir;

    @Test
    void savesLoadsAndDeletes() throws IOException {
        LocalDiskStorageService s = new LocalDiskStorageService(dir.resolve("media").toString());
        String key = UUID.randomUUID() + ".png";
        s.save(key, new byte[]{1, 2, 3});
        assertThat(s.load(key)).isPresent();
        assertThat(Files.readAllBytes(dir.resolve("media").resolve(key))).containsExactly(1, 2, 3);
        assertThatThrownBy(() -> s.save(key, new byte[]{9})).isInstanceOf(IOException.class); // never overwrites
        s.delete(key);
        assertThat(s.load(key)).isEmpty();
    }

    @Test
    void pathTraversalAndOddKeysAreImpossible() throws IOException {
        Files.writeString(dir.resolve("secret.txt"), "x");
        LocalDiskStorageService s = new LocalDiskStorageService(dir.resolve("media").toString());
        for (String bad : new String[]{"../secret.txt", "..\\secret.txt", "/etc/passwd", "a.png", "",
                UUID.randomUUID() + ".svg", UUID.randomUUID() + ".png/../x", UUID.randomUUID().toString().toUpperCase() + ".png"}) {
            assertThat(StorageService.isValidKey(bad)).as(bad).isFalse();
            assertThat(s.load(bad)).as(bad).isEmpty();
            assertThatThrownBy(() -> s.save(bad, new byte[]{1})).isInstanceOf(IOException.class);
        }
        assertThat(StorageService.isValidKey(null)).isFalse();
    }
}
