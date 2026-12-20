package com.project.quizmasterbackend.apisec;

/**
 * State of a server key (spec 8.2). ACTIVE: the newest key of its use. RETIRING: older, still decrypts or verifies for 7 days, not used for
 * new wraps or signatures. RETIRED: past the grace, removed from the key set; its key id is unknown (SEC_KEY_ROTATE).
 * Moves: ACTIVE to RETIRING when a newer key of the same use exists; RETIRING to RETIRED after the grace. Moved by the operator (adding a key file)
 * and the clock; nobody can move a key backwards.
 */
public enum ServerKeyStatus {
    ACTIVE, RETIRING, RETIRED
}
