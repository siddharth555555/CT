package com.ct.attachment;

import com.ct.attachment.dto.DocumentRequest;
import com.ct.attachment.dto.DocumentResponse;
import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.Changes;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.ErrorCode;
import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.common.Specs;
import com.ct.common.Text;
import com.ct.config.ConfigService;
import com.ct.security.CurrentUser;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The site's document vault: drawings, approvals, agreements, reports, bills and warranties, kept as
 * {@link AttachmentPurpose#DOCUMENT} attachments on the project and searchable in one list.
 *
 * <p>Rules:
 * <ul>
 *   <li>Members with VIEW_PROJECT read the vault; UPLOAD_DOCUMENTS adds to it (controller). Suppliers never
 *       see it.</li>
 *   <li>An ONLY_ME document exists only for its uploader: anyone else gets ATTACHMENT_NOT_FOUND, its row is
 *       left out of lists, and the history says only "private document".</li>
 *   <li>A new version names the document it {@code replaces}: revision + 1, and the old one drops out of
 *       the default list (it stays in {@link #versions}). Only the latest version can be replaced.</li>
 *   <li>Only the uploader changes a document's details or removes it (removal is in
 *       {@link AttachmentService#remove}). Documents never lock.</li>
 *   <li>Same file types as other attachments; size limit {@code document.max-mb}.</li>
 * </ul>
 */
@Service
public class DocumentService {

    private final AttachmentRepository attachments;
    private final AttachmentService attachmentService;
    private final ConfigService configService;
    private final AppUserRepository users;
    private final AuditLog audit;

    public DocumentService(AttachmentRepository attachments, AttachmentService attachmentService,
                           ConfigService configService, AppUserRepository users, AuditLog audit) {
        this.attachments = attachments;
        this.attachmentService = attachmentService;
        this.configService = configService;
        this.users = users;
        this.audit = audit;
    }

    /**
     * Adds a document to the vault, or a new version of one when {@code replaces} is set.
     *
     * @throws ApiException INVALID_DOCUMENT_CATEGORY; ATTACHMENT_NOT_FOUND if the replaced document isn't
     *                      one the caller can see; DOCUMENT_REPLACED if it already has a newer version;
     *                      FILE_REQUIRED, FILE_TOO_LARGE, INVALID_FILE_TYPE for the file
     */
    @Transactional
    public DocumentResponse upload(Long projectId, DocumentRequest request, MultipartFile file) {
        String category = category(request.category());
        Attachment old = null;
        if (request.replaces() != null) {
            old = visibleDocument(projectId, request.replaces());
            if (!old.isLatest()) {
                throw new ApiException(ErrorCode.DOCUMENT_REPLACED);
            }
            old.markReplaced();
        }
        StoredFile stored = attachmentService.write(projectId, file, configService.documentMaxBytes());
        Attachment saved = attachments.saveAndFlush(Attachment.document(projectId, stored,
                request.title().trim(), category, Text.trimToNull(request.notes()), request.visibility(), old));
        audit.record(projectId, AuditTarget.ATTACHMENT, saved.getId(), AuditAction.ADDED,
                AttachmentService.describe(saved));
        return DocumentResponse.from(saved, users.findById(CurrentUser.id()).orElse(null));
    }

    /**
     * Search the vault, newest first by default. {@code q} matches title, file name or notes; the date range
     * is on upload time; {@code categories} and {@code uploadedBy} narrow it. Only latest versions unless
     * {@code allVersions}. ONLY_ME documents of other people never appear.
     */
    @Transactional(readOnly = true)
    public PageResponse<DocumentResponse> list(Long projectId, ListParams params, List<String> categories,
                                               Long uploadedBy, boolean allVersions) {
        Long me = CurrentUser.id();
        String text = params.text();
        Specification<Attachment> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("projectId"), projectId));
            where.add(cb.equal(root.get("purpose"), AttachmentPurpose.DOCUMENT));
            where.add(cb.isNull(root.get("removedAt")));
            where.add(cb.or(cb.equal(root.get("visibility"), DocumentVisibility.EVERYONE),
                    cb.equal(root.get("createdBy"), me)));
            if (!allVersions) {
                where.add(cb.isNull(root.get("replacedAt")));
            }
            if (categories != null && !categories.isEmpty()) {
                where.add(root.get("category").in(categories.stream().map(this::category).toList()));
            }
            if (uploadedBy != null) {
                where.add(cb.equal(root.get("createdBy"), uploadedBy));
            }
            if (text != null) {
                where.add(cb.or(Specs.contains(cb, root.get("title"), text),
                        Specs.contains(cb, root.get("fileName"), text),
                        Specs.contains(cb, root.get("notes"), text)));
            }
            Specs.instantRange(cb, root.get("createdAt"), params, where);
            return cb.and(where.toArray(Predicate[]::new));
        };
        Page<Attachment> page = attachments.findAll(spec, params.pageable("createdAt", "id"));
        Map<Long, AppUser> by = users.byIds(page.getContent().stream().map(Attachment::getCreatedBy).toList());
        return PageResponse.of(page, a -> DocumentResponse.from(a, by.get(a.getCreatedBy())));
    }

    /**
     * Every version of a document the caller can see, newest first, starting from the latest whichever
     * version is asked for. Removed versions are skipped.
     *
     * @throws ApiException ATTACHMENT_NOT_FOUND if it isn't a document the caller can see
     */
    @Transactional(readOnly = true)
    public List<DocumentResponse> versions(Long projectId, Long documentId) {
        Long me = CurrentUser.id();
        Attachment latest = visibleDocument(projectId, documentId);
        for (var next = attachments.findFirstByReplacesIdAndRemovedAtIsNull(latest.getId()); next.isPresent();
             next = attachments.findFirstByReplacesIdAndRemovedAtIsNull(latest.getId())) {
            latest = next.get();
        }
        List<Attachment> chain = new ArrayList<>();
        for (Attachment a = latest; a != null;
             a = a.getReplacesId() == null ? null : attachments.findById(a.getReplacesId()).orElse(null)) {
            if (a.isActive() && a.visibleTo(me)) {
                chain.add(a);
            }
        }
        Map<Long, AppUser> by = users.byIds(chain.stream().map(Attachment::getCreatedBy).toList());
        return chain.stream().map(a -> DocumentResponse.from(a, by.get(a.getCreatedBy()))).toList();
    }

    /**
     * Changes a document's title, category, notes and visibility. The file and its versions stay as they
     * are ({@code replaces} is ignored).
     *
     * @throws ApiException ATTACHMENT_NOT_FOUND; ACCESS_DENIED unless the uploader; INVALID_DOCUMENT_CATEGORY
     */
    @Transactional
    public DocumentResponse update(Long projectId, Long documentId, DocumentRequest request) {
        Attachment doc = visibleDocument(projectId, documentId);
        if (!CurrentUser.id().equals(doc.getCreatedBy())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        String category = category(request.category());
        DocumentVisibility before = doc.getVisibility();
        Changes changes = new Changes()
                .field("title", doc.getTitle(), request.title().trim())
                .field("category", doc.getCategory(), category)
                .field("notes", doc.getNotes(), Text.trimToNull(request.notes()))
                .field("visibility", before, request.visibility());
        doc.describe(request.title().trim(), category, Text.trimToNull(request.notes()), request.visibility());
        // A private document's details stay out of the history, which the owner reads.
        String detail = request.visibility() != DocumentVisibility.ONLY_ME ? changes.text()
                : before == DocumentVisibility.ONLY_ME ? "private document"
                : new Changes().field("visibility", before, request.visibility()).text();
        audit.record(projectId, AuditTarget.ATTACHMENT, documentId, AuditAction.UPDATED, detail);
        attachments.flush();
        return DocumentResponse.from(doc, users.findById(doc.getCreatedBy()).orElse(null));
    }

    /** A live document of this project that the caller may see, else ATTACHMENT_NOT_FOUND. */
    private Attachment visibleDocument(Long projectId, Long documentId) {
        Attachment doc = attachments.getOrThrow(documentId, projectId);
        if (doc.getPurpose() != AttachmentPurpose.DOCUMENT || !doc.visibleTo(CurrentUser.id())) {
            throw new ApiException(ErrorCode.ATTACHMENT_NOT_FOUND);
        }
        return doc;
    }

    private String category(String value) {
        Set<String> allowed = configService.documentCategories();
        return Codes.require(value, allowed, ErrorCode.INVALID_DOCUMENT_CATEGORY);
    }
}
