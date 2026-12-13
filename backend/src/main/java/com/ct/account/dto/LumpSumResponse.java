package com.ct.account.dto;

import com.ct.payment.dto.PaymentResponse;

import java.util.List;

/** The per-order payments a lump sum became, all sharing {@code batchId}; each waits for the dealer. */
public record LumpSumResponse(String batchId, List<PaymentResponse> parts) {
}
