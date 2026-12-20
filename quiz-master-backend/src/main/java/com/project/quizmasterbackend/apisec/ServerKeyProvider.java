package com.project.quizmasterbackend.apisec;

import java.util.List;
import java.util.Optional;

/**
 * Where the server's private keys come from (16.0 proposal section 4). Today the keys are PEM files outside the repository
 * ({@link PemServerKeyProvider}); a cloud KMS can implement the same interface later. Private keys never appear in an endpoint, a log, a database
 * row or Git; {@link #publicKeys()} is the only list that leaves the server.
 */
public interface ServerKeyProvider {

    /** False when the switch security.api.enabled is off: there are no keys and the other methods have nothing to return. */
    boolean available();

    /** The newest ACTIVE encryption key (clients wrap to it). */
    ServerKey currentEncKey();

    /** The newest ACTIVE signing key (signs every sealed response and the key set). */
    ServerKey currentSignKey();

    /** An encryption key that may still unwrap: ACTIVE or RETIRING. Empty for an unknown or RETIRED id. */
    Optional<ServerKey> encKey(String kid);

    /** A signing key by id (ACTIVE or RETIRING). */
    Optional<ServerKey> signKey(String kid);

    /** The key set of spec 8.1: ACTIVE and RETIRING keys of both uses, public parts only, encryption keys first. */
    List<ServerKeyInfo> publicKeys();

    /** A provider with no keys, for the default state (switch off). */
    static ServerKeyProvider disabled() {
        return new ServerKeyProvider() {
            @Override
            public boolean available() {
                return false;
            }

            @Override
            public ServerKey currentEncKey() {
                throw new IllegalStateException("security.api.enabled is false: there are no server keys");
            }

            @Override
            public ServerKey currentSignKey() {
                throw new IllegalStateException("security.api.enabled is false: there are no server keys");
            }

            @Override
            public Optional<ServerKey> encKey(String kid) {
                return Optional.empty();
            }

            @Override
            public Optional<ServerKey> signKey(String kid) {
                return Optional.empty();
            }

            @Override
            public List<ServerKeyInfo> publicKeys() {
                return List.of();
            }
        };
    }
}
