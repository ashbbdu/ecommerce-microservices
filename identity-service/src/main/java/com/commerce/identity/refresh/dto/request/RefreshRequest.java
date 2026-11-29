package com.commerce.identity.refresh.dto.request;

import jakarta.validation.constraints.NotBlank;

public record RefreshRequest (
        @NotBlank String refreshToken
) {
//   public static RefreshRequest of (String refreshToken) {
//       return new RefreshRequest(refreshToken);
//   }
}
