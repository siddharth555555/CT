package com.ct.attachment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

import java.io.InputStream;
import java.net.URI;

/**
 * Keeps attachments in an S3-compatible bucket: AWS S3, Cloudflare R2, MinIO, Railway buckets. Used
 * when {@code app.storage.type=s3}. The bucket stays private; files are served through the API, which
 * checks project access on every download.
 */
@Component
@ConditionalOnProperty(name = "app.storage.type", havingValue = "s3")
class S3FileStorage implements FileStorage {

    private final S3Client s3;
    private final String bucket;

    /**
     * @throws IllegalStateException at startup if no bucket is set, so a misconfigured server never starts
     */
    S3FileStorage(@Value("${app.storage.s3.bucket}") String bucket,
                  @Value("${app.storage.s3.endpoint}") String endpoint,
                  @Value("${app.storage.s3.region}") String region,
                  @Value("${app.storage.s3.access-key}") String accessKey,
                  @Value("${app.storage.s3.secret-key}") String secretKey,
                  @Value("${app.storage.s3.path-style}") boolean pathStyle) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("app.storage.s3.bucket (APP_S3_BUCKET) is required when storage is s3");
        }
        AwsCredentialsProvider credentials = accessKey.isBlank()
                ? DefaultCredentialsProvider.builder().build()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        S3ClientBuilder builder = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(region))
                .credentialsProvider(credentials)
                .forcePathStyle(pathStyle);
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        this.s3 = builder.build();
        this.bucket = bucket;
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(bytes));
    }

    @Override
    public InputStream open(String key) {
        return s3.getObject(b -> b.bucket(bucket).key(key));
    }
}
