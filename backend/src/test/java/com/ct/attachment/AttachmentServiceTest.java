package com.ct.attachment;

import com.ct.config.ConfigService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * File type detection and display names for attachments.
 */
class AttachmentServiceTest {

    @Test
    void detectsTypesFromBytes() {
        assertThat(AttachmentService.typeOf(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0})).isEqualTo("image/jpeg");
        assertThat(AttachmentService.typeOf(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .isEqualTo("image/png");
        assertThat(AttachmentService.typeOf("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("image/webp");
        assertThat(AttachmentService.typeOf("%PDF-1.7".getBytes(StandardCharsets.US_ASCII))).isEqualTo("application/pdf");
        assertThat(AttachmentService.typeOf("<html>".getBytes(StandardCharsets.US_ASCII))).isNull();
        assertThat(AttachmentService.typeOf(new byte[]{(byte) 0xFF})).isNull();
    }

    @Test
    void everyConfigurableTypeHasAnExtension() {
        assertThat(AttachmentService.EXTENSIONS.keySet()).isEqualTo(ConfigService.KNOWN_FILE_TYPES);
    }

    @Test
    void cleansFileNames() {
        assertThat(AttachmentService.cleanName("C:\\photos\\site\\truck.jpg", "image/jpeg")).isEqualTo("truck.jpg");
        assertThat(AttachmentService.cleanName("../../etc/bill.pdf", "application/pdf")).isEqualTo("bill.pdf");
        assertThat(AttachmentService.cleanName(" a\u0000b.png ", "image/png")).isEqualTo("ab.png");
        assertThat(AttachmentService.cleanName(null, "image/png")).isEqualTo("file.png");
        assertThat(AttachmentService.cleanName("x".repeat(300), "image/png")).hasSize(200);
    }
}
