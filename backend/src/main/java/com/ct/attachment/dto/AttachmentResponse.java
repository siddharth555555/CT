package com.ct.attachment.dto;

import com.ct.attachment.Attachment;
import com.ct.attachment.AttachmentPurpose;

import java.time.Instant;

/**
 * An attachment's details. The file itself is at {@code GET /projects/{projectId}/attachments/{id}/file}.
 */
public record AttachmentResponse(Long id, AttachmentPurpose purpose, String fileName, String contentType,
                                 long sizeBytes, Long uploadedBy, Instant uploadedAt) {

    public static AttachmentResponse from(Attachment a) {
        return new AttachmentResponse(a.getId(), a.getPurpose(), a.getFileName(), a.getContentType(),
                a.getSizeBytes(), a.getCreatedBy(), a.getCreatedAt());
    }
}
