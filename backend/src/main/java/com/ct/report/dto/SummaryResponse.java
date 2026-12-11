package com.ct.report.dto;

import com.ct.dailylog.dto.DailyLogResponse;
import com.ct.order.DeliveryStatus;
import com.ct.payment.dto.PaymentResponse;
import com.ct.stage.StageStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What happened on site on one day, for the owner (roadmap F24).
 *
 * @param log        the day's "used today" log, or null if nothing was logged
 * @param deliveries order lines whose latest delivery was that day
 * @param stages     stages started or finished that day
 * @param payments   payments made that day; null unless the caller has VIEW_PAYMENTS
 * @param paidTotal  sum of {@code payments}; null with them
 * @param alerts     mismatches open now (not only from that day)
 */
public record SummaryResponse(LocalDate date, DailyLogResponse log, List<Delivery> deliveries, List<StageChange> stages,
                              List<PaymentResponse> payments, BigDecimal paidTotal, List<AlertResponse> alerts) {

    /** @param deliveredQty everything delivered on the line so far */
    public record Delivery(Long orderId, Long lineId, String supplierName, String item, String unit,
                           BigDecimal deliveredQty, DeliveryStatus deliveryStatus) {
    }

    /** @param status the stage's status now; {@code started} / {@code finished} say what happened that day */
    public record StageChange(Long id, String stageCode, Integer floor, StageStatus status, boolean started,
                              boolean finished) {
    }
}
