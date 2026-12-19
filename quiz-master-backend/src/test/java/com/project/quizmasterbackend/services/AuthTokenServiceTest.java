package com.project.quizmasterbackend.services;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuthTokenServiceTest {

    @Test
    void theHashIsSha256InHexAndNeverTheToken() {
        // SHA-256("abc")
        assertThat(AuthTokenService.hash("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        String token = "Zm9vYmFy";
        assertThat(AuthTokenService.hash(token)).hasSize(64).doesNotContain(token).isEqualTo(AuthTokenService.hash(token));
        assertThat(AuthTokenService.hash(token)).isNotEqualTo(AuthTokenService.hash(token + "x"));
    }
}
