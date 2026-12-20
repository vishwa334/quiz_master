package com.project.quizmasterbackend.apisec;

/** What a key pair is for. A key is used only for its purpose (spec 3.2). */
public enum KeyUse {
    ENC("enc", "RSA-OAEP-256"),
    SIG("sig", "PS256");

    private final String json;
    private final String alg;

    KeyUse(String json, String alg) {
        this.json = json;
        this.alg = alg;
    }

    /** "enc" or "sig", as in the key set (spec 8.1). */
    public String json() {
        return json;
    }

    public String alg() {
        return alg;
    }
}
