package com.example.batch.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Request body for starting a file load. The pattern blocks path traversal such as {@code ../../etc/passwd}. */
public record LoadRequest(
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9._-]+", message = "must be a plain file name")
        String fileName) {
}
