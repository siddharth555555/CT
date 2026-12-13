package com.ct.payment.dto;

import jakarta.validation.constraints.Size;

/** A short note with a yes/no answer, e.g. why a payment wasn't received. */
public record AnswerRequest(@Size(max = 500) String note) {
}
