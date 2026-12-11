package com.ct.attachment;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Live (not removed) attachments, read by target. The {@code for*} methods load a whole page's
 * attachments in one query and group them by target id, for list responses. Vault documents are
 * searched with a {@code Specification} (see {@link DocumentService#list}).
 */
public interface AttachmentRepository extends JpaRepository<Attachment, Long>, JpaSpecificationExecutor<Attachment> {

    /** The live newer version of a document, if any. */
    Optional<Attachment> findFirstByReplacesIdAndRemovedAtIsNull(Long replacesId);

    List<Attachment> findByOrderLineIdInAndRemovedAtIsNullOrderByIdAsc(Collection<Long> orderLineIds);

    List<Attachment> findByDeliveryIdInAndRemovedAtIsNullOrderByIdAsc(Collection<Long> deliveryIds);

    List<Attachment> findByStageIdInAndRemovedAtIsNullOrderByIdAsc(Collection<Long> stageIds);

    List<Attachment> findByMilestoneIdInAndRemovedAtIsNullOrderByIdAsc(Collection<Long> milestoneIds);

    List<Attachment> findByDailyLogIdInAndRemovedAtIsNullOrderByIdAsc(Collection<Long> dailyLogIds);

    long countByOrderLineIdAndRemovedAtIsNull(Long orderLineId);

    long countByDeliveryIdAndRemovedAtIsNull(Long deliveryId);

    long countByStageIdAndRemovedAtIsNull(Long stageId);

    long countByMilestoneIdAndRemovedAtIsNull(Long milestoneId);

    long countByDailyLogIdAndRemovedAtIsNull(Long dailyLogId);

    Optional<Attachment> findByIdAndProjectIdAndRemovedAtIsNull(Long id, Long projectId);

    /** A live attachment of this project, or ATTACHMENT_NOT_FOUND. */
    default Attachment getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectIdAndRemovedAtIsNull(id, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.ATTACHMENT_NOT_FOUND));
    }

    /** Delivery id -> its photos, oldest first. */
    default Map<Long, List<AttachmentResponse>> forDeliveries(Collection<Long> deliveryIds) {
        return deliveryIds.isEmpty() ? Map.of()
                : group(findByDeliveryIdInAndRemovedAtIsNullOrderByIdAsc(deliveryIds), Attachment::getDeliveryId);
    }

    /** Order line id -> its bill files, oldest first. */
    default Map<Long, List<AttachmentResponse>> forOrderLines(Collection<Long> orderLineIds) {
        return orderLineIds.isEmpty() ? Map.of()
                : group(findByOrderLineIdInAndRemovedAtIsNullOrderByIdAsc(orderLineIds), Attachment::getOrderLineId);
    }

    /** Stage id -> its attachments, oldest first. */
    default Map<Long, List<AttachmentResponse>> forStages(Collection<Long> stageIds) {
        return stageIds.isEmpty() ? Map.of()
                : group(findByStageIdInAndRemovedAtIsNullOrderByIdAsc(stageIds), Attachment::getStageId);
    }

    /** Milestone id -> its attachments, oldest first. */
    default Map<Long, List<AttachmentResponse>> forMilestones(Collection<Long> milestoneIds) {
        return milestoneIds.isEmpty() ? Map.of()
                : group(findByMilestoneIdInAndRemovedAtIsNullOrderByIdAsc(milestoneIds), Attachment::getMilestoneId);
    }

    /** Daily log id -> its site photos, oldest first. */
    default Map<Long, List<AttachmentResponse>> forDailyLogs(Collection<Long> dailyLogIds) {
        return dailyLogIds.isEmpty() ? Map.of()
                : group(findByDailyLogIdInAndRemovedAtIsNullOrderByIdAsc(dailyLogIds), Attachment::getDailyLogId);
    }

    private static Map<Long, List<AttachmentResponse>> group(List<Attachment> rows, Function<Attachment, Long> key) {
        return rows.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new,
                Collectors.mapping(AttachmentResponse::from, Collectors.toList())));
    }
}
