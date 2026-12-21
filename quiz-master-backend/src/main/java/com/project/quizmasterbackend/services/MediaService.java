package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.models.MediaPurpose;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.learning.LearningSettings;
import com.project.quizmasterbackend.storage.StorageService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.ImageType;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The media library: PNG, JPEG and WebP images up to 2 MB. The type comes from the file's magic bytes only (client
 * content type and file name are ignored), the storage key is random, and SVG or any other type is rejected.
 */
@Service
public class MediaService {

    public static final long MAX_BYTES = 2L * 1024 * 1024;
    /** Images larger than this (width x height) are not decoded into PDFs. */
    static final long MAX_PDF_PIXELS = 25_000_000L;

    private static final Logger log = LoggerFactory.getLogger(MediaService.class);

    private final MediaAssetRepository assets;
    private final StorageService storage;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final LearningSettings learningSettings;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public MediaService(MediaAssetRepository assets, StorageService storage, AuditService audit, TenantLookup lookup,
                        LearningSettings learningSettings, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.assets = assets;
        this.storage = storage;
        this.audit = audit;
        this.lookup = lookup;
        this.learningSettings = learningSettings;
    }

    /** Platform admin upload: belongs to the shared library (no owner organisation). */
    @Transactional
    public MediaView upload(MultipartFile file) {
        return MediaView.from(store(file, null, MediaPurpose.LIBRARY));
    }

    /** Creator upload: same image rules, owned by the caller's creator workspace. */
    @Transactional
    public MediaView uploadForOrganisation(MultipartFile file) {
        return MediaView.from(store(file, lookup.organisationId(), MediaPurpose.LIBRARY));
    }

    /**
     * College staff upload (college admin or teacher): the same image rules, owned by the caller's college, and the college's total is
     * kept under its quota (admin setting, 500 MB by default) so a college cannot fill the disk.
     */
    @Transactional
    public MediaView uploadForCollege(MultipartFile file) {
        long organisationId = lookup.organisationId();
        requireQuota(organisationId, file == null ? 0 : file.getSize());
        return MediaView.from(store(file, organisationId, MediaPurpose.LIBRARY));
    }

    /** A cover image of a learning item (library rules; a college's cover counts against its quota). The caller links it to the item. */
    @Transactional
    public MediaAsset storeLearningCover(MultipartFile file, Long organisationId, boolean college) {
        if (college) requireQuota(organisationId, file == null ? 0 : file.getSize());
        return store(file, organisationId, MediaPurpose.LEARNING_COVER);
    }

    /** An image made by the server itself (the first-page thumbnail of a PDF note). Same checks, no quota refusal. */
    @Transactional
    public MediaAsset storeGeneratedImage(byte[] bytes, String name, Long organisationId, MediaPurpose purpose) {
        return storeBytes(bytes, name, organisationId, purpose);
    }

    /** Bytes the college's media already use (all purposes). */
    @Transactional(readOnly = true)
    public long usedBytes(long organisationId) {
        return assets.totalBytesOfOrganisation(organisationId);
    }

    private void requireQuota(long organisationId, long incoming) {
        long quota = learningSettings.collegeMediaQuotaBytes();
        long used = assets.totalBytesOfOrganisation(organisationId);
        if (used + incoming > quota) {
            throw new ApiException(HttpStatus.CONFLICT, "MEDIA_QUOTA_EXCEEDED",
                    "Your college's media storage is full (" + mb(used) + " of " + mb(quota) + " used). Delete unused images or ask the platform admin for more space.",
                    Map.of("usedBytes", Long.toString(used), "quotaBytes", Long.toString(quota)));
        }
    }

    private static String mb(long bytes) {
        return java.math.BigDecimal.valueOf(bytes).divide(java.math.BigDecimal.valueOf(1024L * 1024), 1, java.math.RoundingMode.HALF_UP) + " MB";
    }

    /**
     * A profile photo or a college logo: the same image rules as the library (PNG, JPEG or WebP, 2 MB, type from the bytes, no SVG),
     * but kept out of the libraries. The caller links the new asset to its owner and deletes the one it replaces.
     */
    @Transactional
    public MediaAsset storeProfileImage(MultipartFile file, Long organisationId, MediaPurpose purpose) {
        return store(file, organisationId, purpose);
    }

    /** Removes an image and its file (after the owner stopped using it). */
    @Transactional
    public void deleteAsset(MediaAsset asset) {
        if (asset == null) return;
        assets.delete(asset);
        storage.delete(asset.getStorageKey());
    }

    /** The image's bytes with its type and size, for embedding in a PDF; null when it is missing or too large to decode safely. */
    @Transactional(readOnly = true)
    public Image image(Long mediaId) {
        if (mediaId == null) return null;
        MediaAsset a = assets.findById(mediaId).orElse(null);
        if (a == null) return null;
        long pixels = (long) (a.getWidth() == null ? 0 : a.getWidth()) * (a.getHeight() == null ? 0 : a.getHeight());
        if (pixels <= 0 || pixels > MAX_PDF_PIXELS) return null;
        Resource r = storage.load(a.getStorageKey()).orElse(null);
        if (r == null) return null;
        try (java.io.InputStream in = r.getInputStream()) {
            return new Image(in.readAllBytes(), a.getContentType(), a.getWidth(), a.getHeight());
        } catch (IOException e) {
            log.warn("Could not read media {}", a.getId(), e);
            return null;
        }
    }

    /** An image ready to embed. */
    public record Image(byte[] bytes, String contentType, int width, int height) {
    }

    private MediaAsset store(MultipartFile file, Long organisationId, MediaPurpose purpose) {
        if (file == null || file.isEmpty()) throw new FieldValidationException("file", "Choose an image to upload");
        if (file.getSize() > MAX_BYTES) throw new FieldValidationException("file", "Image must be 2 MB or smaller");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new FieldValidationException("file", "The file could not be read");
        }
        return storeBytes(bytes, file.getOriginalFilename(), organisationId, purpose);
    }

    private MediaAsset storeBytes(byte[] bytes, String originalName, Long organisationId, MediaPurpose purpose) {
        if (bytes.length > MAX_BYTES) throw new FieldValidationException("file", "Image must be 2 MB or smaller");
        ImageType type = ImageType.detect(bytes)
                .orElseThrow(() -> new FieldValidationException("file", "Only PNG, JPEG or WebP images are allowed"));
        int[] size = dimensions(type, bytes);
        if (size == null && type != ImageType.WEBP) {
            throw new FieldValidationException("file", "The file is not a valid " + type.name() + " image");
        }
        long actor = lookup.context().userId();
        String key = UUID.randomUUID() + "." + type.extension();
        try {
            storage.save(key, bytes);
        } catch (IOException e) {
            log.error("Could not store media file", e);
            throw new IllegalStateException("Could not store the file", e);
        }
        try {
            MediaAsset a = new MediaAsset();
            a.setStorageKey(key);
            a.setOriginalName(cleanName(originalName));
            a.setContentType(type.contentType());
            a.setSizeBytes(bytes.length);
            a.setWidth(size == null ? null : size[0]);
            a.setHeight(size == null ? null : size[1]);
            a.setOrganisationId(organisationId);
            a.setUploadedBy(actor);
            a.setPurpose(purpose);
            a = assets.save(a);
            audit.record(actor, organisationId, AuditAction.MEDIA_UPLOADED, "MEDIA", a.getId(), key);
            return a;
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    /** The platform admin's library (images without an owner organisation). Newest first, cursor = media id. */
    @Transactional(readOnly = true)
    public CursorPage<MediaView> list(Long cursor, int limit) {
        return page((root, query, cb) -> cb.and(cb.isNull(root.get("organisationId")), cb.equal(root.get("purpose"), MediaPurpose.LIBRARY)), cursor, limit);
    }

    /** Only the caller's own creator media. Newest first, cursor = media id. */
    @Transactional(readOnly = true)
    public CursorPage<MediaView> listForOrganisation(Long cursor, int limit) {
        long orgId = lookup.organisationId();
        return page((root, query, cb) -> cb.and(cb.equal(root.get("organisationId"), orgId), cb.equal(root.get("purpose"), MediaPurpose.LIBRARY)), cursor, limit);
    }

    private CursorPage<MediaView> page(Specification<MediaAsset> spec, Long cursor, int limit) {
        var rows = CursorPaging.fetch(assets, spec, cursor, limit);
        return CursorPaging.page(rows, limit, MediaAsset::getId, page -> page.stream().map(MediaView::from).toList());
    }

    /** A stored file together with its detected content type. */
    public record Stored(Resource resource, String contentType, long sizeBytes) {
    }

    /** Unknown key, or a key whose file is missing: 404. */
    @Transactional(readOnly = true)
    public Stored load(String key) {
        MediaAsset a = assets.findByStorageKey(key).orElseThrow(() -> new NotFoundException("Media", key));
        // Covers and thumbnails of college-only or department-only learning content are not public: they come from /api/learning/items/{id}/cover.
        if ((a.getPurpose() == MediaPurpose.LEARNING_COVER || a.getPurpose() == MediaPurpose.LEARNING_THUMB) && !usedByPublicLearning(a.getId())) {
            throw new NotFoundException("Media", key);
        }
        Resource r = storage.load(key).orElseThrow(() -> new NotFoundException("Media", key));
        return new Stored(r, a.getContentType(), a.getSizeBytes());
    }

    /** True when a PUBLIC learning item (or the pending edit of one) shows the image as its cover or its note's thumbnail. */
    private boolean usedByPublicLearning(long mediaId) {
        Boolean used = jdbc.queryForObject("select exists (select 1 from learning_item i where i.visibility = 'PUBLIC' and i.cover_media_id = ?) "
                + "or exists (select 1 from learning_note_file f join learning_item i on i.id = f.item_id where i.visibility = 'PUBLIC' and f.thumbnail_media_id = ?) "
                + "or exists (select 1 from learning_item_revision r join learning_item i on i.id = r.item_id where i.visibility = 'PUBLIC' "
                + "and (r.cover_media_id = ? or r.file_thumbnail_media_id = ?))", Boolean.class, mediaId, mediaId, mediaId, mediaId);
        return Boolean.TRUE.equals(used);
    }

    /** Reads width and height from the header only (the pixels are never decoded). Null when it cannot be read. */
    static int[] dimensions(ImageType type, byte[] bytes) {
        if (type == ImageType.WEBP) return ImageType.webpSize(bytes);
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                return w > 0 && h > 0 ? new int[]{w, h} : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String cleanName(String name) {
        if (name == null) return null;
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").trim();
        if (n.length() > 255) n = n.substring(0, 255);
        return n.isEmpty() ? null : n;
    }
}
