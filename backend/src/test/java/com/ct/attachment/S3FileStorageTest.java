package com.ct.attachment;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S3 storage setup. Talking to a real bucket is checked by hand against MinIO / R2 (see README).
 */
class S3FileStorageTest {

    @Test
    void needsABucket() {
        assertThatThrownBy(() -> new S3FileStorage(" ", "", "us-east-1", "", "", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_S3_BUCKET");
    }

    @Test
    void buildsForAnS3CompatibleEndpoint() {
        assertThatCode(() -> new S3FileStorage("ct-files", "http://localhost:9000", "auto", "key", "secret", true))
                .doesNotThrowAnyException();
    }
}
