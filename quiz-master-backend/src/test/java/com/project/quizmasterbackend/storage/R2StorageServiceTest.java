package com.project.quizmasterbackend.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.Resource;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.io.ByteArrayInputStream;
import java.nio.file.FileAlreadyExistsException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;

/** R2StorageService against an in-memory fake of the S3 calls it makes (no network, no containers). */
class R2StorageServiceTest {

    private final Map<String, byte[]> objects = new HashMap<>();
    private final Map<String, Map<Integer, byte[]>> uploads = new HashMap<>();
    private final List<Integer> partSizes = new ArrayList<>();
    private int aborted;
    private int putCalls;
    private S3Client s3;
    private R2StorageService storage;

    @BeforeEach
    void setUp() {
        s3 = Mockito.mock(S3Client.class);
        Mockito.when(s3.headObject(any(HeadObjectRequest.class))).thenAnswer(i -> {
            HeadObjectRequest r = i.getArgument(0);
            byte[] b = objects.get(r.key());
            if (b == null) throw NoSuchKeyException.builder().statusCode(404).message("missing").build();
            return HeadObjectResponse.builder().contentLength((long) b.length).lastModified(Instant.parse("2026-12-21T10:00:00Z")).build();
        });
        Mockito.when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenAnswer(i -> {
            PutObjectRequest r = i.getArgument(0);
            RequestBody body = i.getArgument(1);
            putCalls++;
            if ("*".equals(r.ifNoneMatch()) && objects.containsKey(r.key())) {
                throw S3Exception.builder().statusCode(412).message("precondition").build();
            }
            objects.put(r.key(), body.contentStreamProvider().newStream().readAllBytes());
            return PutObjectResponse.builder().build();
        });
        Mockito.when(s3.getObject(any(GetObjectRequest.class))).thenAnswer(i -> {
            GetObjectRequest r = i.getArgument(0);
            byte[] b = objects.get(r.key());
            if (b == null) throw NoSuchKeyException.builder().statusCode(404).message("missing").build();
            return new ResponseInputStream<>(GetObjectResponse.builder().build(), AbortableInputStream.create(new ByteArrayInputStream(b)));
        });
        Mockito.when(s3.deleteObject(any(DeleteObjectRequest.class))).thenAnswer(i -> {
            objects.remove(((DeleteObjectRequest) i.getArgument(0)).key());
            return DeleteObjectResponse.builder().build();
        });
        Mockito.when(s3.createMultipartUpload(any(CreateMultipartUploadRequest.class))).thenAnswer(i -> {
            String id = UUID.randomUUID().toString();
            uploads.put(id, new HashMap<>());
            return CreateMultipartUploadResponse.builder().uploadId(id).build();
        });
        Mockito.when(s3.uploadPart(any(UploadPartRequest.class), any(RequestBody.class))).thenAnswer(i -> {
            UploadPartRequest r = i.getArgument(0);
            byte[] b = ((RequestBody) i.getArgument(1)).contentStreamProvider().newStream().readAllBytes();
            uploads.get(r.uploadId()).put(r.partNumber(), b);
            partSizes.add(b.length);
            return UploadPartResponse.builder().eTag("e" + r.partNumber()).build();
        });
        Mockito.when(s3.completeMultipartUpload(any(CompleteMultipartUploadRequest.class))).thenAnswer(i -> {
            CompleteMultipartUploadRequest r = i.getArgument(0);
            Map<Integer, byte[]> parts = uploads.remove(r.uploadId());
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            for (CompletedPart p : r.multipartUpload().parts()) out.write(parts.get(p.partNumber()));
            objects.put(r.key(), out.toByteArray());
            return CompleteMultipartUploadResponse.builder().build();
        });
        Mockito.when(s3.abortMultipartUpload(any(AbortMultipartUploadRequest.class))).thenAnswer(i -> {
            aborted++;
            uploads.remove(((AbortMultipartUploadRequest) i.getArgument(0)).uploadId());
            return AbortMultipartUploadResponse.builder().build();
        });
        storage = new R2StorageService(s3, "bucket");
    }

    private static String key(String ext) {
        return UUID.randomUUID() + "." + ext;
    }

    @Test
    void savesLoadsAndDeletes() throws IOException {
        String key = key("png");
        storage.save(key, new byte[]{1, 2, 3});
        Resource r = storage.load(key).orElseThrow();
        assertThat(r.contentLength()).isEqualTo(3);
        assertThat(r.lastModified()).isPositive();
        try (InputStream in = r.getInputStream()) {
            assertThat(in.readAllBytes()).containsExactly(1, 2, 3);
        }
        storage.delete(key);
        assertThat(storage.load(key)).isEmpty();
    }

    @Test
    void neverOverwritesAnExistingKey() throws IOException {
        String key = key("pdf");
        storage.save(key, new byte[]{1});
        assertThatThrownBy(() -> storage.save(key, new byte[]{9})).isInstanceOf(FileAlreadyExistsException.class);
        assertThatThrownBy(() -> storage.save(key, new ByteArrayInputStream(new byte[]{9}))).isInstanceOf(FileAlreadyExistsException.class);
        assertThat(objects.get(key)).containsExactly(1);
    }

    @Test
    void aRaceLostAtTheStoreIsStillRefused() {
        String key = key("csv");
        // head says "free" but the object appears before the put: the store's If-None-Match answers 412
        objects.put(key, new byte[]{7});
        Mockito.when(s3.headObject(any(HeadObjectRequest.class))).thenThrow(NoSuchKeyException.builder().statusCode(404).message("x").build());
        assertThatThrownBy(() -> storage.save(key, new byte[]{9})).isInstanceOf(FileAlreadyExistsException.class);
        assertThat(objects.get(key)).containsExactly(7);
    }

    @Test
    void invalidKeysAreRejectedEverywhere() {
        for (String bad : new String[]{null, "", "../etc/passwd", "abc.png", UUID.randomUUID() + ".exe", UUID.randomUUID() + "/x.png"}) {
            assertThatThrownBy(() -> storage.save(bad, new byte[]{1})).isInstanceOf(IOException.class);
            assertThatThrownBy(() -> storage.save(bad, new ByteArrayInputStream(new byte[]{1}))).isInstanceOf(IOException.class);
            assertThat(storage.load(bad)).isEmpty();
            storage.delete(bad);
        }
        assertThat(objects).isEmpty();
        Mockito.verify(s3, Mockito.never()).headObject(any(HeadObjectRequest.class));
        Mockito.verify(s3, Mockito.never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void missingKeyLoadsEmptyAndDeleteIsBestEffort() {
        assertThat(storage.load(key("png"))).isEmpty();
        Mockito.when(s3.deleteObject(any(DeleteObjectRequest.class))).thenThrow(S3Exception.builder().statusCode(500).message("boom").build());
        storage.delete(key("png")); // does not throw
    }

    @Test
    void smallStreamIsOneRequest() throws IOException {
        String key = key("pdf");
        storage.save(key, new ByteArrayInputStream(new byte[]{5, 6}));
        assertThat(putCalls).isEqualTo(1);
        assertThat(objects.get(key)).containsExactly(5, 6);
        Mockito.verify(s3, Mockito.never()).createMultipartUpload(any(CreateMultipartUploadRequest.class));
    }

    @Test
    void largeStreamIsUploadedInPartsAndKeptIntact() throws IOException {
        byte[] data = new byte[R2StorageService.PART_SIZE * 2 + 1234];
        new Random(1).nextBytes(data);
        String key = key("pdf");
        storage.save(key, new ByteArrayInputStream(data));
        assertThat(partSizes).containsExactly(R2StorageService.PART_SIZE, R2StorageService.PART_SIZE, 1234);
        assertThat(objects.get(key)).isEqualTo(data);
        assertThat(putCalls).isZero();
    }

    @Test
    void streamExactlyOnePartLongIsStillComplete() throws IOException {
        byte[] data = new byte[R2StorageService.PART_SIZE];
        new Random(2).nextBytes(data);
        String key = key("pdf");
        storage.save(key, new ByteArrayInputStream(data));
        assertThat(objects.get(key)).isEqualTo(data);
    }

    @Test
    void failedStreamAbortsTheMultipartUploadAndStoresNothing() {
        String key = key("pdf");
        InputStream broken = new InputStream() {
            private int n;

            @Override
            public int read() throws IOException {
                if (n++ > R2StorageService.PART_SIZE + 10) throw new IOException("connection lost");
                return 1;
            }
        };
        assertThatThrownBy(() -> storage.save(key, broken)).isInstanceOf(IOException.class);
        assertThat(aborted).isEqualTo(1);
        assertThat(objects).isEmpty();
        assertThat(uploads).isEmpty();
    }

    @Test
    void startupFailsClearlyWhenSettingsAreMissingAndNeverShowsSecrets() {
        assertThatThrownBy(() -> new R2StorageService("", "AKIDSECRET", "", "", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("R2_SECRET_ACCESS_KEY").hasMessageContaining("R2_BUCKET").hasMessageContaining("R2_ACCOUNT_ID")
                .hasMessageNotContaining("AKIDSECRET");
        // complete settings build a client without contacting anything
        assertThat(new R2StorageService("acct", "key", "secret", "bkt", "")).isNotNull();
    }

    @Test
    void beanIsChosenByTheStorageTypeSetting() {
        ApplicationContextRunner base = new ApplicationContextRunner().withUserConfiguration(LocalDiskStorageService.class, R2StorageService.class);
        base.run(c -> assertThat(c).hasSingleBean(LocalDiskStorageService.class).doesNotHaveBean(R2StorageService.class));
        base.withPropertyValues("app.storage.type=local").run(c -> assertThat(c).hasSingleBean(LocalDiskStorageService.class).doesNotHaveBean(R2StorageService.class));
        base.withPropertyValues("app.storage.type=").run(c -> assertThat(c).hasSingleBean(LocalDiskStorageService.class).doesNotHaveBean(R2StorageService.class));
        base.withPropertyValues("app.storage.type=r2", "app.storage.r2.account-id=a", "app.storage.r2.access-key-id=k",
                "app.storage.r2.secret-access-key=s", "app.storage.r2.bucket=b")
                .run(c -> assertThat(c).hasSingleBean(R2StorageService.class).doesNotHaveBean(LocalDiskStorageService.class));
        base.withPropertyValues("app.storage.type=r2").run(c -> assertThat(c).hasFailed());
    }
}
