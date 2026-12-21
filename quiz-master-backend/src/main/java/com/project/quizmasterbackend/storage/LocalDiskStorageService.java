package com.project.quizmasterbackend.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

/** Stores media files in one folder: env MEDIA_DIR (default ./media). Keys are validated, so no path can escape it. */
@Service
@ConditionalOnExpression("'${app.storage.type:local}'.trim().isEmpty() or '${app.storage.type:local}'.trim().equalsIgnoreCase('local')")
public class LocalDiskStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalDiskStorageService.class);

    private final Path root;

    public LocalDiskStorageService(@Value("${app.media.dir:./media}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    @Override
    public void save(String key, byte[] content) throws IOException {
        Path target = resolve(key).orElseThrow(() -> new IOException("Invalid storage key"));
        Files.createDirectories(root);
        Files.write(target, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    @Override
    public void save(String key, InputStream content) throws IOException {
        Path target = resolve(key).orElseThrow(() -> new IOException("Invalid storage key"));
        Files.createDirectories(root);
        try (InputStream in = content) {
            Files.copy(in, target); // fails if the key exists (never overwrites)
        } catch (java.nio.file.FileAlreadyExistsException e) {
            throw e; // somebody else's file: leave it alone
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(target); // a half-written file is never kept
            throw e;
        }
    }

    @Override
    public Optional<Resource> load(String key) {
        return resolve(key).filter(Files::isRegularFile).map(FileSystemResource::new);
    }

    @Override
    public void delete(String key) {
        resolve(key).ifPresent(p -> {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                log.warn("Could not delete media file {}", key);
            }
        });
    }

    private Optional<Path> resolve(String key) {
        if (!StorageService.isValidKey(key)) return Optional.empty();
        Path p = root.resolve(key).normalize();
        return p.startsWith(root) ? Optional.of(p) : Optional.empty();
    }
}
