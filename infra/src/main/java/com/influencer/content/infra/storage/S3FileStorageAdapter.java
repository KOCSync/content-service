package com.influencer.content.infra.storage;

import com.influencer.content.core.application.port.out.FileStoragePort;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.io.InputStream;
import java.net.URI;
import java.time.Duration;

/**
 * Lưu draft video trên MinIO (S3-compatible).
 * Bucket riêng: draft-videos.
 */
@Component
@ConditionalOnProperty(name = "app.storage.type", havingValue = "s3", matchIfMissing = true)
public class S3FileStorageAdapter implements FileStoragePort {

    private static final Logger log = LoggerFactory.getLogger(S3FileStorageAdapter.class);

    private final S3Client s3Client;
    private final S3Presigner presigner;
    private final String bucket;

    public S3FileStorageAdapter(
            @Value("${app.storage.s3.endpoint}") String endpoint,
            @Value("${app.storage.s3.region:us-east-1}") String region,
            @Value("${app.storage.s3.access-key}") String accessKey,
            @Value("${app.storage.s3.secret-key}") String secretKey,
            @Value("${app.storage.s3.bucket}") String bucket) {

        AwsBasicCredentials credentials = AwsBasicCredentials.create(accessKey, secretKey);
        S3Configuration s3Config = S3Configuration.builder()
                .pathStyleAccessEnabled(true)
                .build();

        this.s3Client = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .serviceConfiguration(s3Config)
                .build();

        this.presigner = S3Presigner.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(credentials))
                .serviceConfiguration(s3Config)
                .build();

        this.bucket = bucket;
        log.info("S3FileStorageAdapter – endpoint={}, bucket={}", endpoint, bucket);
    }

    @PostConstruct
    public void init() {
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            log.info("S3 bucket '{}' da ton tai", bucket);
        } catch (Exception notFound) {
            try {
                s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
                log.info("Da tao S3 bucket '{}'", bucket);
            } catch (Exception e) {
                log.info("S3 bucket '{}' da duoc tao boi instance khac", bucket);
            }
        }
    }

    @Override
    public String save(String relativePath, InputStream data, long contentLength) {
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(relativePath)
                        .contentLength(contentLength)
                        .build(),
                RequestBody.fromInputStream(data, contentLength));
        return relativePath;
    }

    @Override
    public String getSignedUrl(String relativePath, Duration ttl) {
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucket)
                .key(relativePath)
                // Giới hạn rủi ro khi URL bị leak: trình duyệt tải về thay vì phát trực tiếp
                // + MIME cố định video/mp4 (không cho phép sniffing DOM/script).
                .responseContentDisposition("attachment")
                .responseContentType("video/mp4")
                .build();
        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .getObjectRequest(getObjectRequest)
                .build();
        return presigner.presignGetObject(presignRequest).url().toString();
    }

    @Override
    public void delete(String relativePath) {
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(relativePath).build());
    }

    @Override
    public InputStream open(String relativePath) {
        return s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(relativePath).build());
    }

    /** Presigned PUT — Content-Type nằm trong chữ ký, client sai MIME bị 403. */
    @Override
    public String presignPutUrl(String relativePath, Duration ttl, String contentType) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(relativePath)
                .contentType(contentType)
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(ttl)
                .putObjectRequest(putObjectRequest)
                .build();
        return presigner.presignPutObject(presignRequest).url().toString();
    }

    /** HEAD object — null nếu object chưa tồn tại (NoSuchKey). */
    @Override
    public StoredObjectInfo head(String relativePath) {
        try {
            var head = s3Client.headObject(
                    HeadObjectRequest.builder().bucket(bucket).key(relativePath).build());
            return new StoredObjectInfo(
                    head.contentLength() != null ? head.contentLength() : 0,
                    head.contentType());
        } catch (software.amazon.awssdk.services.s3.model.NoSuchKeyException e) {
            return null;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) {
                return null;
            }
            throw e;
        }
    }
}