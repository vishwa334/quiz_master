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

    @Test
    void streamsAnUploadToDiskWithoutOverwritingAndCleansUpAfterAFailure() throws IOException {
        LocalDiskStorageService s = new LocalDiskStorageService(dir.resolve("stream").toString());
        String key = UUID.randomUUID() + ".pdf";
        s.save(key, new java.io.ByteArrayInputStream(new byte[]{1, 2, 3, 4}));
        assertThat(Files.readAllBytes(dir.resolve("stream").resolve(key))).containsExactly(1, 2, 3, 4);
        assertThatThrownBy(() -> s.save(key, new java.io.ByteArrayInputStream(new byte[]{9}))).isInstanceOf(IOException.class);
        assertThat(Files.readAllBytes(dir.resolve("stream").resolve(key))).containsExactly(1, 2, 3, 4); // the first file is untouched
        String broken = UUID.randomUUID() + ".pdf";
        java.io.InputStream failing = new java.io.InputStream() {
            int n;
            @Override public int read() throws IOException {
                if (n++ > 3) throw new IOException("disk gone");
                return 7;
            }
        };
        assertThatThrownBy(() -> s.save(broken, failing)).isInstanceOf(IOException.class);
        assertThat(s.load(broken)).isEmpty(); // no half-written file is left
        assertThatThrownBy(() -> s.save("../escape.pdf", new java.io.ByteArrayInputStream(new byte[]{1}))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> s.save(UUID.randomUUID() + ".exe", new java.io.ByteArrayInputStream(new byte[]{1}))).isInstanceOf(Exception.class);
    }
}
