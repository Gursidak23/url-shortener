package com.moonshot.urlshortener.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Username and password rules are checked by AccountService, with friendlier messages. */
public record SignupRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 200) String password,
        @Size(max = 200) String inviteCode) {
}
