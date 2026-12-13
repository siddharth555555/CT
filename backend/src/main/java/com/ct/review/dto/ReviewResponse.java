package com.ct.review.dto;

import com.ct.review.SupplierReview;

import java.time.Instant;

/** @param projectName shown to the supplier so they know which order it's about */
public record ReviewResponse(Long id, Long orderId, String projectName, int rating, String comment, String reply,
                             Instant repliedAt, Instant at) {

    public static ReviewResponse from(SupplierReview r) {
        return new ReviewResponse(r.getId(), r.getOrder().getId(), r.getOrder().getProject().getName(),
                r.getRating(), r.getComment(), r.getReply(), r.getRepliedAt(), r.getCreatedAt());
    }
}
