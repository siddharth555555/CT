package com.ct.review;

import com.ct.review.dto.ReplyRequest;
import com.ct.review.dto.ReviewRequest;
import com.ct.review.dto.ReviewResponse;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Rating a supplier on an order, and the supplier's replies. */
@RestController
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /** The caller's own rating on the order; empty body if none yet. */
    @GetMapping("/projects/{projectId}/orders/{orderId}/review")
    @PreAuthorize("@access.can(#projectId, 'VIEW_ORDERS')")
    public ReviewResponse mine(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId) {
        return reviewService.mine(CurrentUser.id(), projectId, orderId);
    }

    /** Adds or changes the caller's rating (same call either way). */
    @PutMapping("/projects/{projectId}/orders/{orderId}/review")
    @PreAuthorize("@access.can(#projectId, 'VIEW_ORDERS')")
    public ReviewResponse rate(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                               @Valid @RequestBody ReviewRequest request) {
        return reviewService.rate(CurrentUser.id(), projectId, orderId, request);
    }

    @GetMapping("/me/supplier/reviews")
    public List<ReviewResponse> forMe() {
        return reviewService.forSupplier(CurrentUser.id());
    }

    @PostMapping("/me/supplier/reviews/{reviewId}/reply")
    public ReviewResponse reply(@PathVariable @Positive Long reviewId, @Valid @RequestBody ReplyRequest request) {
        return reviewService.reply(CurrentUser.id(), reviewId, request.reply());
    }
}
