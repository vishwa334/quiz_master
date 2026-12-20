package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** The public face of a server key in the key set (spec 8.1): the public key only. Dates are YYYY-MM-DD. */
@JsonPropertyOrder({"kid", "use", "alg", "bits", "spki", "status", "createdAt", "expiresAt"})
public record ServerKeyInfo(String kid, String use, String alg, int bits, String spki, String status, String createdAt, String expiresAt) {
}
