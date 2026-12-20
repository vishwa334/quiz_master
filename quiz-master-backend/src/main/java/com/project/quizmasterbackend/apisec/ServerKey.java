package com.project.quizmasterbackend.apisec;

import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;

/** A server key pair held in memory. The private key is never printed, logged or returned: {@link #toString} shows the id only. */
public final class ServerKey {

    private final String kid;
    private final KeyUse use;
    private final PrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final byte[] spki;
    private final LocalDate createdAt;
    private final LocalDate expiresAt;

    public ServerKey(String kid, KeyUse use, PrivateKey privateKey, RSAPublicKey publicKey, LocalDate createdAt, LocalDate expiresAt) {
        this.kid = kid;
        this.use = use;
        this.privateKey = privateKey;
        this.publicKey = publicKey;
        this.spki = publicKey.getEncoded();
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public String kid() {
        return kid;
    }

    public KeyUse use() {
        return use;
    }

    public PrivateKey privateKey() {
        return privateKey;
    }

    public RSAPublicKey publicKey() {
        return publicKey;
    }

    /** SPKI DER of the public key. */
    public byte[] spki() {
        return spki.clone();
    }

    public String spkiSha256() {
        return RsaKeys.spkiSha256(spki);
    }

    public LocalDate createdAt() {
        return createdAt;
    }

    public LocalDate expiresAt() {
        return expiresAt;
    }

    @Override
    public String toString() {
        return "ServerKey[" + kid + "]";
    }
}
