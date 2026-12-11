package com.ct.attachment.dto;

import com.ct.attachment.Attachment;
import com.ct.attachment.DocumentVisibility;
import com.ct.user.AppUser;

import java.time.Instant;

/**
 * A vault document. The file itself is at {@code GET /projects/{projectId}/attachments/{id}/file}.
 *
 * @param revision   1 for a first upload, then 2, 3... for each new version
 * @param replacesId the version before this one, or null
 * @param latest     false once a newer version has been uploaded
 * @param uploadedByName the uploader's name, or their phone if they have none
 */
public record DocumentResponse(Long id, String title, String category, String notes, DocumentVisibility visibility,
                               int revision, Long replacesId, boolean latest, String fileName, String contentType,
                               long sizeBytes, Long uploadedBy, String uploadedByName, Instant uploadedAt,
                               Instant updatedAt) {

    public static DocumentResponse from(Attachment a, AppUser uploader) {
        return new DocumentResponse(a.getId(), a.getTitle(), a.getCategory(), a.getNotes(), a.getVisibility(),
                a.getRevision(), a.getReplacesId(), a.isLatest(), a.getFileName(), a.getContentType(),
                a.getSizeBytes(), a.getCreatedBy(), uploader == null ? null : uploader.displayName(),
                a.getCreatedAt(), a.getUpdatedAt());
    }
}
