package com.arsiwooqq.apigateway.dto;

public record AuthSignupRequest(
        String email,
        String password
) {
}
