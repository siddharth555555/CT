package com.ct.order;

import com.ct.common.ListParams;
import com.ct.common.PageResponse;
import com.ct.order.dto.AcceptOrderRequest;
import com.ct.order.dto.BillRequest;
import com.ct.order.dto.CorrectDeliveryRequest;
import com.ct.order.dto.CreateOrderRequest;
import com.ct.order.dto.DeliveryRequest;
import com.ct.order.dto.OrderResponse;
import com.ct.order.dto.StockResponse;
import com.ct.order.dto.TruckArrivedRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Orders, their deliveries (one per truck) and bills, and the project's stock. A supplier only ever sees their own
 * orders (others are 404 to them).
 */
@RestController
@RequestMapping("/projects/{projectId}")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'PLACE_ORDER')")
    public OrderResponse place(@PathVariable @Positive Long projectId,
                               @Valid @RequestBody CreateOrderRequest request) {
        return orderService.place(projectId, request);
    }

    /**
     * Filtered, paged, newest first. {@code status} takes several values (comma-separated);
     * {@code unchecked=true} keeps orders with a delivery waiting for the site's check; the date range
     * is on when the order was placed.
     */
    @GetMapping("/orders")
    @PreAuthorize("@access.can(#projectId, 'VIEW_ORDERS')")
    public PageResponse<OrderResponse> list(@PathVariable @Positive Long projectId,
                                            @Valid @ModelAttribute ListParams params,
                                            @RequestParam(required = false) List<OrderStatus> status,
                                            @RequestParam(required = false) @Positive Long supplierId,
                                            @RequestParam(defaultValue = "false") boolean unchecked) {
        return orderService.list(projectId, params, status, supplierId, unchecked);
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("@access.can(#projectId, 'VIEW_ORDERS')")
    public OrderResponse get(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId) {
        return orderService.get(projectId, orderId);
    }

    /** The supplier, the owner, or whoever placed it for a supplier not on the app yet (checked in the service). */
    @PostMapping("/orders/{orderId}/accept")
    @PreAuthorize("@access.can(#projectId, 'RESPOND_ORDER') or @access.can(#projectId, 'PLACE_ORDER')")
    public OrderResponse accept(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                @RequestBody(required = false) AcceptOrderRequest request) {
        return orderService.accept(projectId, orderId, request == null ? null : request.expectedOn());
    }

    @PostMapping("/orders/{orderId}/reject")
    @PreAuthorize("@access.can(#projectId, 'RESPOND_ORDER') or @access.can(#projectId, 'PLACE_ORDER')")
    public OrderResponse reject(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId) {
        return orderService.reject(projectId, orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize("@access.can(#projectId, 'PLACE_ORDER')")
    public OrderResponse cancel(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId) {
        return orderService.cancel(projectId, orderId);
    }

    /** A truck logged as it arrives, with no order before: creates the order and the truck together. */
    @PostMapping("/deliveries")
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY')")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse truckArrived(@PathVariable @Positive Long projectId,
                                      @Valid @RequestBody TruckArrivedRequest request) {
        return orderService.truckArrived(projectId, request);
    }

    /** One truck unloading; latitude/longitude (both or neither) record where the phone was. */
    @PostMapping("/orders/{orderId}/lines/{lineId}/delivery")
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY')")
    public OrderResponse recordDelivery(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                        @PathVariable @Positive Long lineId,
                                        @Valid @RequestBody DeliveryRequest request) {
        return orderService.recordDelivery(projectId, orderId, lineId, request);
    }

    @PutMapping("/orders/{orderId}/lines/{lineId}/bill")
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY')")
    public OrderResponse setBill(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                 @PathVariable @Positive Long lineId, @Valid @RequestBody BillRequest request) {
        return orderService.setBill(projectId, orderId, lineId, request);
    }

    /** A recount of one truck (e.g. to settle a dispute); it goes back to the site for checking. */
    @PutMapping("/orders/{orderId}/deliveries/{deliveryId}")
    @PreAuthorize("@access.can(#projectId, 'RECORD_DELIVERY')")
    public OrderResponse correctDelivery(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                         @PathVariable @Positive Long deliveryId,
                                         @Valid @RequestBody CorrectDeliveryRequest request) {
        return orderService.correctDelivery(projectId, orderId, deliveryId, request.quantity());
    }

    @PostMapping("/orders/{orderId}/deliveries/{deliveryId}/confirm")
    @PreAuthorize("@access.can(#projectId, 'CONFIRM_DELIVERY')")
    public OrderResponse confirm(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                 @PathVariable @Positive Long deliveryId) {
        return orderService.checkDelivery(projectId, orderId, deliveryId, true);
    }

    @PostMapping("/orders/{orderId}/deliveries/{deliveryId}/dispute")
    @PreAuthorize("@access.can(#projectId, 'CONFIRM_DELIVERY')")
    public OrderResponse dispute(@PathVariable @Positive Long projectId, @PathVariable @Positive Long orderId,
                                 @PathVariable @Positive Long deliveryId) {
        return orderService.checkDelivery(projectId, orderId, deliveryId, false);
    }

    /** Ordered / delivered / confirmed per item, across live orders. */
    @GetMapping("/stock")
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<StockResponse> stock(@PathVariable @Positive Long projectId) {
        return orderService.stock(projectId);
    }
}
