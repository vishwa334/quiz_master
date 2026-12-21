package com.project.quizmasterbackend.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.AbortMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.UploadPartRequest;

import java.nio.file.FileAlreadyExistsException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Stores uploads in a Cloudflare R2 bucket (S3-compatible). Selected with STORAGE_TYPE=r2. Same contract as the local disk store:
 * keys are validated, an existing key is never overwritten, large streams are uploaded in parts (never fully in memory) and
 * {@link #load} returns a streaming resource. Secrets are never logged.
 */
@Service
@ConditionalOnExpression("'${app.storage.type:local}'.trim().equalsIgnoreCase('r2')")
public class R2StorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(R2StorageService.class);

    /** S3 needs every part but the last to be at least 5 MB; 8 MB keeps a 20 MB PDF to three requests. */
    static final int PART_SIZE = 8 * 1024 * 1024;

    private final S3Client s3;
    private final String bucket;

    @org.springframework.beans.factory.annotation.Autowired
    public R2StorageService(@Value("${app.storage.r2.account-id:}") String accountId,
                            @Value("${app.storage.r2.access-key-id:}") String accessKeyId,
                            @Value("${app.storage.r2.secret-access-key:}") String secretAccessKey,
                            @Value("${app.storage.r2.bucket:}") String bucket,
                            @Value("${app.storage.r2.endpoint:}") String endpoint) {
        this(buildClient(accountId, accessKeyId, secretAccessKey, bucket, endpoint), bucket.trim());
    }

    /** For tests: any S3 client. */
    R2StorageService(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    private static S3Client buildClient(String accountId, String accessKeyId, String secretAccessKey, String bucket, String endpoint) {
        List<String> missing = new ArrayList<>();
        if (blank(accessKeyId)) missing.add("R2_ACCESS_KEY_ID");
        if (blank(secretAccessKey)) missing.add("R2_SECRET_ACCESS_KEY");
        if (blank(bucket)) missing.add("R2_BUCKET");
        if (blank(accountId) && blank(endpoint)) missing.add("R2_ACCOUNT_ID");
        if (!missing.isEmpty()) {
            throw new IllegalStateException("STORAGE_TYPE=r2 needs these settings, but they are empty: " + String.join(", ", missing)
                    + ". Set them (see docs/DEPLOYMENT_GUIDE.md, Uploads on Render: Cloudflare R2) or use STORAGE_TYPE=local.");
        }
        String url = blank(endpoint) ? "https://" + accountId.trim() + ".r2.cloudflarestorage.com" : endpoint.trim();
        return S3Client.builder()
                .endpointOverride(URI.create(url))
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKeyId.trim(), secretAccessKey.trim())))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                // R2 does not accept the SDK's default CRC trailer checksums on streaming uploads.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public void save(String key, byte[] content) throws IOException {
        requireValid(key);
        failIfExists(key);
        try {
            putOnce(key, RequestBody.fromBytes(content));
        } catch (S3Exception e) {
            throw wrap(key, e);
        }
    }

    @Override
    public void save(String key, InputStream content) throws IOException {
        requireValid(key);
        try (InputStream in = content) {
            failIfExists(key);
            byte[] first = in.readNBytes(PART_SIZE);
            if (first.length < PART_SIZE) { // fits in one request
                try {
                    putOnce(key, RequestBody.fromBytes(first));
                } catch (S3Exception e) {
                    throw wrap(key, e);
                }
                return;
            }
            multipart(key, first, in);
        }
    }

    private void multipart(String key, byte[] first, InputStream in) throws IOException {
        String uploadId;
        try {
            uploadId = s3.createMultipartUpload(CreateMultipartUploadRequest.builder().bucket(bucket).key(key).build()).uploadId();
        } catch (S3Exception e) {
            throw wrap(key, e);
        }
        try {
            List<CompletedPart> parts = new ArrayList<>();
            byte[] buf = first;
            int number = 1;
            while (buf.length > 0) {
                String etag = s3.uploadPart(UploadPartRequest.builder().bucket(bucket).key(key).uploadId(uploadId).partNumber(number).build(),
                        RequestBody.fromBytes(buf)).eTag();
                parts.add(CompletedPart.builder().partNumber(number).eTag(etag).build());
                number++;
                buf = buf.length < PART_SIZE ? new byte[0] : in.readNBytes(PART_SIZE);
            }
            s3.completeMultipartUpload(CompleteMultipartUploadRequest.builder().bucket(bucket).key(key).uploadId(uploadId)
                    .multipartUpload(CompletedMultipartUpload.builder().parts(parts).build()).build());
        } catch (IOException | RuntimeException e) {
            try {
                s3.abortMultipartUpload(AbortMultipartUploadRequest.builder().bucket(bucket).key(key).uploadId(uploadId).build());
            } catch (RuntimeException ignored) {
                log.warn("Could not abort the upload of {}", key);
            }
            if (e instanceof S3Exception s) throw wrap(key, s);
            throw e;
        }
    }

    /** If-None-Match: * makes the store itself refuse to overwrite, even when two saves race. */
    private void putOnce(String key, RequestBody body) {
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).ifNoneMatch("*").build(), body);
    }

    private void failIfExists(String key) throws IOException {
        if (head(key).isPresent()) throw new FileAlreadyExistsException(key);
    }

    private static IOException wrap(String key, S3Exception e) {
        if (e.statusCode() == 412) return new FileAlreadyExistsException(key); // precondition failed: the key exists
        return new IOException("Object storage request failed (HTTP " + e.statusCode() + ") for " + key, e);
    }

    private static void requireValid(String key) throws IOException {
        if (!StorageService.isValidKey(key)) throw new IOException("Invalid storage key");
    }

    private Optional<HeadObjectResponse> head(String key) {
        try {
            return Optional.of(s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) return Optional.empty();
            throw e;
        }
    }

    @Override
    public Optional<Resource> load(String key) {
        if (!StorageService.isValidKey(key)) return Optional.empty();
        try {
            return head(key).map(h -> new ObjectResource(key, h.contentLength() == null ? -1 : h.contentLength(),
                    h.lastModified() == null ? 0 : h.lastModified().toEpochMilli()));
        } catch (RuntimeException e) {
            log.warn("Could not read {} from object storage: {}", key, e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void delete(String key) {
        if (!StorageService.isValidKey(key)) return;
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (RuntimeException e) {
            log.warn("Could not delete {} from object storage", key);
        }
    }

    /** One stored object. The bytes are fetched only when someone opens the stream, so nothing is held in memory. */
    private final class ObjectResource extends AbstractResource {
        private final String key;
        private final long length;
        private final long modified;

        ObjectResource(String key, long length, long modified) {
            this.key = key;
            this.length = length;
            this.modified = modified;
        }

        @Override
        public String getDescription() {
            return "R2 object [" + key + "]";
        }

        @Override
        public String getFilename() {
            return key;
        }

        @Override
        public boolean exists() {
            return true;
        }

        @Override
        public long contentLength() {
            return length;
        }

        @Override
        public long lastModified() {
            return modified;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            try {
                return s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
            } catch (NoSuchKeyException e) {
                throw new java.io.FileNotFoundException(getDescription() + " does not exist");
            } catch (S3Exception e) {
                throw wrap(key, e);
            }
        }
    }
}
