package com.ct.attachment.dto;

import com.ct.attachment.DocumentVisibility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * A vault document's details: sent as form fields beside the file on upload, or as JSON to change them.
 *
 * @param category   a code from config {@code document.categories}, e.g. DRAWING
 * @param visibility EVERYONE on the site, or ONLY_ME
 * @param replaces   on upload only: the document this is a new version of; ignored when changing details
 */
public record DocumentRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 30) String category,
        @Size(max = 500) String notes,
        @NotNull DocumentVisibility visibility,
        @Positive Long replaces) {
}
