package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.models.MediaPurpose;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Stores the PDF of a note. The type comes from the file's first bytes ("%PDF-"; the client's content type and name are ignored), the
 * size is checked against the admin setting, the bytes are streamed to a temporary file (never held in memory whole), checked and
 * read for page count and thumbnail, then streamed into the StorageService under a random key. Nothing ever reaches the file system
 * under a name the client chose.
 */
@Component
public class LearningFiles {

    private static final Logger log = LoggerFactory.getLogger(LearningFiles.class);
    private static final byte[] MAGIC = {'%', 'P', 'D', 'F', '-'};

    /** A stored PDF, before it is linked to a note (or a pending revision). */
    public record Stored(String storageKey, String originalName, long sizeBytes, Integer pageCount, String sha256, Long thumbnailMediaId) {
    }

    private final StorageService storage;
    private final PdfInspector inspector;
    private final MediaService media;
    private final MediaAssetRepository assets;
    private final LearningSettings settings;

    public LearningFiles(StorageService storage, PdfInspector inspector, MediaService media, MediaAssetRepository assets, LearningSettings settings) {
        this.storage = storage;
        this.inspector = inspector;
        this.media = media;
        this.assets = assets;
        this.settings = settings;
    }

    /**
     * Validates and stores the upload. Whatever the surrounding transaction does, files written here are removed again if it rolls back.
     *
     * @param organisationId owner of the generated thumbnail image (null = the platform library)
     */
    public Stored store(MultipartFile file, Long organisationId) {
        long max = settings.noteMaxBytes();
        if (file == null || file.isEmpty()) throw new FieldValidationException("file", "Choose a PDF file to upload");
        if (file.getSize() > max) throw tooLarge(max);
        Path temp = null;
        String key = UUID.randomUUID() + ".pdf";
        try {
            temp = Files.createTempFile("learning-note-", ".pdf");
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long size;
            try (InputStream in = file.getInputStream(); OutputStream out = new DigestOutputStream(Files.newOutputStream(temp), sha)) {
                size = copyLimited(in, out, max);
            }
            if (size == 0) throw new FieldValidationException("file", "Choose a PDF file to upload");
            if (!startsWithPdfMagic(temp)) throw new FieldValidationException("file", "Only PDF files are allowed");
            PdfInspector.Info info = inspector.inspect(temp);
            try (InputStream in = Files.newInputStream(temp)) {
                storage.save(key, in);
            }
            onRollbackDelete(key);
            Long thumb = null;
            if (info.thumbnailPng() != null) {
                try {
                    MediaAsset t = media.storeGeneratedImage(info.thumbnailPng(), "note-thumbnail.png", organisationId, MediaPurpose.LEARNING_THUMB);
                    thumb = t.getId();
                } catch (RuntimeException e) {
                    log.info("Thumbnail of a PDF note was not stored ({}); the generic icon is used", e.getMessage());
                }
            }
            return new Stored(key, LearningRules.fileName(file.getOriginalFilename()), size, info.pages(), HexFormat.of().formatHex(sha.digest()), thumb);
        } catch (IOException e) {
            storage.delete(key);
            log.error("Could not store a PDF note", e);
            throw new IllegalStateException("Could not store the file", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    log.warn("Could not delete temporary file {}", temp);
                }
            }
        }
    }

    /** Removes a stored PDF and its thumbnail right away (a draft that was discarded, an upload that must be undone). */
    public void deleteNow(String storageKey, Long thumbnailMediaId) {
        if (storageKey != null) storage.delete(storageKey);
        deleteThumbnail(thumbnailMediaId);
    }

    /** Removes a replaced or discarded PDF once the current transaction has committed (a rollback keeps the file the database still points to). */
    public void deleteAfterCommit(String storageKey, Long thumbnailMediaId) {
        if (storageKey == null && thumbnailMediaId == null) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (storageKey != null) storage.delete(storageKey);
                }
            });
        } else if (storageKey != null) {
            storage.delete(storageKey);
        }
        deleteThumbnail(thumbnailMediaId);
    }

    private void deleteThumbnail(Long thumbnailMediaId) {
        if (thumbnailMediaId == null) return;
        assets.findById(thumbnailMediaId).ifPresent(media::deleteAsset);
    }

    private void onRollbackDelete(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storage.delete(key);
            }
        });
    }

    static long copyLimited(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw tooLarge(max);
            out.write(buf, 0, n);
        }
        return total;
    }

    static boolean startsWithPdfMagic(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(MAGIC.length);
            return java.util.Arrays.equals(head, MAGIC);
        }
    }

    private static FieldValidationException tooLarge(long max) {
        return new FieldValidationException("file", "The PDF must be " + (max / (1024 * 1024)) + " MB or smaller");
    }
}
