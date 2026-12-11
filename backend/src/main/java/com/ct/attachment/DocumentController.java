package com.ct.attachment;

import com.ct.attachment.dto.DocumentRequest;
import com.ct.attachment.dto.DocumentResponse;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * The site's document vault. Files are opened and removed through the attachment endpoints
 * ({@code /projects/{projectId}/attachments/{id}/file}, {@code DELETE /projects/{projectId}/attachments/{id}}).
 */
@RestController
@RequestMapping("/projects/{projectId}/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    /** Multipart: a {@code file} part plus the {@link DocumentRequest} fields as form fields. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'UPLOAD_DOCUMENTS')")
    public DocumentResponse upload(@PathVariable @Positive Long projectId,
                                   @Valid @ModelAttribute DocumentRequest request,
                                   @RequestPart("file") MultipartFile file) {
        return documentService.upload(projectId, request, file);
    }

    /**
     * Search: {@code q} (title, file name, notes), {@code from}/{@code to} on upload date, {@code category}
     * (several, comma-separated), {@code uploadedBy} (a user id), {@code allVersions=true} for older versions.
     */
    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public PageResponse<DocumentResponse> list(@PathVariable @Positive Long projectId,
                                               @Valid @ModelAttribute ListParams params,
                                               @RequestParam(required = false) List<String> category,
                                               @RequestParam(required = false) @Positive Long uploadedBy,
                                               @RequestParam(defaultValue = "false") boolean allVersions) {
        return documentService.list(projectId, params, category, uploadedBy, allVersions);
    }

    /** All versions of a document, newest first. */
    @GetMapping("/{documentId}/versions")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<DocumentResponse> versions(@PathVariable @Positive Long projectId,
                                           @PathVariable @Positive Long documentId) {
        return documentService.versions(projectId, documentId);
    }

    /** Title, category, notes and visibility; the uploader only. */
    @PutMapping("/{documentId}")
    @PreAuthorize("@access.can(#projectId, 'UPLOAD_DOCUMENTS')")
    public DocumentResponse update(@PathVariable @Positive Long projectId,
                                   @PathVariable @Positive Long documentId,
                                   @Valid @RequestBody DocumentRequest request) {
        return documentService.update(projectId, documentId, request);
    }
}
