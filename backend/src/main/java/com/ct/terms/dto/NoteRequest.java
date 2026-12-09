package com.ct.terms.dto;

import jakarta.validation.constraints.Size;

/** @param note optional reason for a decline, a withdrawal or a rejection */
public record NoteRequest(@Size(max = 500) String note) {

    /** The note, or null when the body was left out. */
    public static String of(NoteRequest request) {
        return request == null ? null : request.note();
    }
}
