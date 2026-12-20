package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.project.quizmasterbackend.apisec.QmSecTestSupport.hex;
import static com.project.quizmasterbackend.apisec.QmSecTestSupport.utf8;
import static com.project.quizmasterbackend.apisec.QmSecTestSupport.vectors;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reproduces EVERY deterministic test vector of docs/security/16.1-PROTOCOL-SPEC.md section 17 byte for byte (key ids, fingerprints, all path and query
 * cases, canonical strings, AAD, body and ek hashes, AES-GCM output) and verifies the randomised ones (RSA-PSS signatures and RSA-OAEP wraps, from Web Crypto
 * and from Java) with the TEST ONLY keys of Appendix A.
 */
class QmSecVectorsTest {

    static final JsonNode V = vectors();

    // ---------------------------------------------------------------- 17.1 keys

    @Test
    void keyIdsAndFingerprintsMatchTheSpec() {
        assertThat(RsaKeys.clientKeyId(true, QmSecTestSupport.spki("client-sign"))).isEqualTo(V.get("cliSigKid").asText()).isEqualTo("dev-sig-pXugSGD-OB1b-2OdAc42Nw");
        assertThat(RsaKeys.clientKeyId(false, QmSecTestSupport.spki("client-enc"))).isEqualTo(V.get("cliEncKid").asText()).isEqualTo("dev-enc-luwEVDAYXUe4f02bWbVf_g");
        assertThat(RsaKeys.spkiSha256(QmSecTestSupport.spki("server-enc"))).isEqualTo(V.get("srvEncSpkiSha256").asText()).isEqualTo("X5iCTr_a9PwdqeocM3_xjTHnsVAjvfmI1K8GDxGUcEM");
        assertThat(RsaKeys.spkiSha256(QmSecTestSupport.spki("server-sign"))).isEqualTo(V.get("srvSignSpkiSha256").asText()).isEqualTo("RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE");
        assertThat(RsaKeys.spkiSha256(QmSecTestSupport.spki("client-enc"))).isEqualTo(V.get("cliEncSpkiSha256").asText()).isEqualTo("luwEVDAYXUe4f02bWbVf_giomiXC0MUxPmFmDQhclfg");
        assertThat(RsaKeys.spkiSha256(QmSecTestSupport.spki("client-sign"))).isEqualTo(V.get("cliSigSpkiSha256").asText()).isEqualTo("pXugSGD-OB1b-2OdAc42N3Aseh1QrTTR7_u-ngiG46w");
        assertThat(RsaKeys.TEST_ONLY_FINGERPRINTS).containsExactlyInAnyOrder("X5iCTr_a9PwdqeocM3_xjTHnsVAjvfmI1K8GDxGUcEM",
                "RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE", "luwEVDAYXUe4f02bWbVf_giomiXC0MUxPmFmDQhclfg", "pXugSGD-OB1b-2OdAc42N3Aseh1QrTTR7_u-ngiG46w");
    }

    @Test
    void allFourTestKeysAreRsa3072WithExponent65537AndPrivateMatchesPublic() {
        for (String name : List.of("server-enc", "server-sign", "client-enc", "client-sign")) {
            RSAPublicKey pub = QmSecTestSupport.publicKey(name);
            RSAPrivateCrtKey priv = QmSecTestSupport.privateKey(name);
            assertThat(pub.getModulus().bitLength()).as(name).isEqualTo(3072);
            assertThat(pub.getPublicExponent().intValueExact()).isEqualTo(65537);
            assertThat(priv.getModulus()).as(name + " private matches public").isEqualTo(pub.getModulus());
            assertThat(RsaKeys.publicOf(priv).getEncoded()).isEqualTo(pub.getEncoded());
        }
    }

    @Test
    void theEmptyBodyHashIsTheSpecConstant() {
        assertThat(QmSecCrypto.sha256B64(new byte[0])).isEqualTo(V.get("emptySha256").asText()).isEqualTo(QmSec.EMPTY_BODY_HASH);
    }

    // ---------------------------------------------------------------- 5.4 canonicalisation cases

    @Test
    void everyPathCaseOfTheSpecIsReproduced() {
        JsonNode cases = V.get("pathCases");
        assertThat(cases.size()).isEqualTo(10);
        for (JsonNode c : cases) {
            String raw = c.get(0).asText(), expected = c.get(1).asText();
            if (expected.equals("REJECT")) {
                assertThatThrownBy(() -> Canonicalizer.path(raw)).as(raw).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
            } else {
                assertThat(Canonicalizer.path(raw)).as(raw).isEqualTo(expected);
            }
        }
    }

    @Test
    void everyQueryCaseOfTheSpecIsReproduced() {
        JsonNode cases = V.get("queryCases");
        assertThat(cases.size()).isEqualTo(11);
        for (JsonNode c : cases) {
            String raw = c.get(0).asText(), expected = c.get(1).asText();
            if (expected.equals("REJECT")) {
                assertThatThrownBy(() -> Canonicalizer.query(raw)).as(raw).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
            } else {
                assertThat(Canonicalizer.query(raw)).as(raw).isEqualTo(expected);
            }
        }
        assertThat(Canonicalizer.query(null)).isEqualTo("-");
    }

    @Test
    void theSpecTablesAreTheSameAsTheVectorFile() {
        String spec = QmSecTestSupport.specText();
        if (spec == null) return;                            // the module is built without the docs folder
        for (JsonNode c : V.get("pathCases")) {
            assertThat(spec).contains("| `" + c.get(0).asText() + "` | " + (c.get(1).asText().equals("REJECT") ? "reject `SEC_ENVELOPE_INVALID`" : "`" + c.get(1).asText() + "`") + " |");
        }
        for (JsonNode c : V.get("queryCases")) {
            String raw = c.get(0).asText().isEmpty() ? "(empty)" : c.get(0).asText();
            assertThat(spec).contains("| `" + raw + "` | " + (c.get(1).asText().equals("REJECT") ? "reject `SEC_ENVELOPE_INVALID`" : "`" + c.get(1).asText() + "`") + " |");
        }
    }

    @Test
    void theVectorFileAndTheKeyFilesAreTheValuesPrintedInTheSpec() {
        String spec = QmSecTestSupport.specText();
        if (spec == null) return;
        for (String[] path : new String[][]{{"r1", "aadSha256"}, {"r1", "canonicalSha256"}, {"r1", "ctHex"}, {"r1", "ct"}, {"r1", "ek"}, {"r1", "sig"}, {"r1", "bodyHash"},
                {"r1", "ekHash"}, {"r2", "canonicalSha256"}, {"r2", "sig"}, {"s1", "aadSha256"}, {"s1", "canonicalSha256"}, {"s1", "ctHex"}, {"s1", "ek"}, {"s1", "sig"},
                {"p1", "canonicalSha256"}, {"p1", "sig"}, {"p1", "encProof"}, {"p1", "encProofSecret"}, {"jca", "r1.sig"}, {"jca", "r2.sig"}, {"jca", "s1.sig"}, {"jca", "s1.ek"}}) {
            String value = path[0].equals("jca") ? V.get("jca").get(path[1]).asText() : V.get(path[0]).get(path[1]).asText();
            assertThat(spec).as(path[0] + "." + path[1]).contains(value);
        }
        assertThat(spec).contains(V.get("r1").get("plaintextHex").asText());
        for (String name : List.of("server-enc", "server-sign", "client-enc", "client-sign")) {
            for (String kind : List.of("private", "public")) {
                String pem = QmSecTestSupport.pem(name, kind);
                String body = pem.replace("\r", "").strip();
                assertThat(spec.replace("\r", "")).as(name + " " + kind + " key file equals Appendix A").contains(body);
            }
        }
    }

    // ---------------------------------------------------------------- 17.2 R1: encrypted, signed request

    @Test
    void r1_canonicalStringAadAndHashesAreReproducedByteForByte() {
        JsonNode r1 = V.get("r1");
        RequestEnvelope env = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r1Headers(V)));
        byte[] httpBody = Base64Url.decode(r1.get("ct").asText());
        assertThat(hex(httpBody)).isEqualTo(r1.get("ctHex").asText());

        CanonicalString canonical = env.canonical(Canonicalizer.method("PUT"), Canonicalizer.path(r1.get("rawPath").asText()),
                Canonicalizer.query(r1.get("rawQuery").asText()), httpBody);
        assertThat(canonical.lines()).hasSize(17);
        assertThat(canonical.text()).isEqualTo(r1.get("canonical").asText());
        assertThat(QmSecCrypto.sha256B64(canonical.text())).isEqualTo("wuTg7rrs-7KJrpb3Fve5o1yaY2YsbihzWYJVs-Pz2yM").isEqualTo(r1.get("canonicalSha256").asText());
        assertThat(new String(canonical.aad(), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo(r1.get("aad").asText());
        assertThat(QmSecCrypto.sha256B64(canonical.aad())).isEqualTo("w0ZlhfAvnWNHUuvKOxSS0E_FooRNyQUAszxxinN0qqk").isEqualTo(r1.get("aadSha256").asText());
        assertThat(canonical.lines().get(14)).as("ek hash line").isEqualTo(r1.get("ekHash").asText());
        assertThat(canonical.lines().get(15)).as("iv line").isEqualTo("oKGio6Slpqeoqaqr");
        assertThat(canonical.lines().get(16)).as("body hash line").isEqualTo(r1.get("bodyHash").asText()).isEqualTo("HcXvITLPhg650JDDDyWBavpqvTmpfc4RaoEOiVJ58dE");
    }

    @Test
    void r1_aesGcmOutputIsReproducedByteForByteAndDecryptsBack() {
        JsonNode r1 = V.get("r1");
        byte[] key = Base64Url.decode(r1.get("aesKey").asText());
        byte[] iv = Base64Url.decode(r1.get("iv").asText());
        byte[] aad = utf8(r1.get("aad").asText());
        byte[] plaintext = Base64Url.decode(r1.get("plaintext").asText());
        assertThat(hex(plaintext)).isEqualTo(r1.get("plaintextHex").asText());
        assertThat(new String(plaintext, java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("{\"optionIds\":[7,9],\"text\":\"Café – naïve ✓\"}");

        byte[] ct = QmSecCrypto.aesGcmEncrypt(key, iv, aad, plaintext);
        assertThat(hex(ct)).isEqualTo(r1.get("ctHex").asText());
        assertThat(Base64Url.encode(ct)).isEqualTo(r1.get("ct").asText());
        assertThat(QmSecCrypto.aesGcmDecrypt(key, iv, aad, ct)).isEqualTo(plaintext);
    }

    @Test
    void r1_signaturesFromWebCryptoAndFromJavaVerifyWithTheClientSigningKey() {
        JsonNode r1 = V.get("r1");
        RSAPublicKey clientSign = QmSecTestSupport.publicKey("client-sign");
        byte[] canonical = utf8(r1.get("canonical").asText());
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, Base64Url.decode(r1.get("sig").asText()))).as("Web Crypto signature").isTrue();
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, Base64Url.decode(V.get("jca").get("r1.sig").asText()))).as("JCA signature").isTrue();
        // a fresh signature of ours verifies too (RSA-PSS is randomised, so it is not compared byte for byte)
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, QmSecCrypto.pssSign(QmSecTestSupport.privateKey("client-sign"), canonical))).isTrue();
    }

    @Test
    void r1_wrappedKeysFromWebCryptoAndFromJavaUnwrapWithTheServerEncryptionKey() {
        JsonNode r1 = V.get("r1");
        RSAPrivateCrtKey serverEnc = QmSecTestSupport.privateKey("server-enc");
        byte[] aesKey = Base64Url.decode(r1.get("aesKey").asText());
        assertThat(QmSecCrypto.oaepUnwrap(serverEnc, Base64Url.decode(r1.get("ek").asText()))).as("Web Crypto wrap").isEqualTo(aesKey);
        assertThat(QmSecCrypto.oaepUnwrap(serverEnc, Base64Url.decode(V.get("jca").get("r1.ek").asText()))).as("JCA wrap").isEqualTo(aesKey);
        byte[] wrapped = QmSecCrypto.oaepWrap(QmSecTestSupport.publicKey("server-enc"), aesKey);
        assertThat(wrapped).hasSize(384);
        assertThat(QmSecCrypto.oaepUnwrap(serverEnc, wrapped)).isEqualTo(aesKey);
    }

    @Test
    void r1_theServerSideDecryptionStepGivesTheOriginalPlaintext() {
        JsonNode r1 = V.get("r1");
        RequestEnvelope env = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r1Headers(V)));
        byte[] httpBody = Base64Url.decode(r1.get("ct").asText());
        CanonicalString canonical = env.canonical("PUT", Canonicalizer.path(r1.get("rawPath").asText()), Canonicalizer.query(r1.get("rawQuery").asText()), httpBody);
        assertThat(QmSecCrypto.pssVerify(QmSecTestSupport.publicKey("client-sign"), canonical.bytes(), env.sig())).isTrue();
        byte[] plain = QmSecCrypto.decryptPayload(QmSecTestSupport.privateKey("server-enc"), env.ek(), env.iv(), canonical.aad(), httpBody);
        assertThat(plain).isEqualTo(Base64Url.decode(r1.get("plaintext").asText()));
        assertThat(env.nonceHash()).hasSize(32);
    }

    // ---------------------------------------------------------------- 17.3 R2: sign-only GET with query

    @Test
    void r2_canonicalStringIsReproducedAndBothSignaturesVerify() {
        JsonNode r2 = V.get("r2");
        RequestEnvelope env = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r2Headers(V)));
        assertThat(env.encrypted()).isFalse();
        assertThat(env.kid()).isNull();
        assertThat(env.cekid()).isNull();
        assertThat(env.contentType()).isNull();
        String query = Canonicalizer.query(r2.get("rawQuery").asText());
        assertThat(query).isEqualTo("dept=1&dept=3&from=2026-12-01&q=Jos%C3%A9%20Kumar&to=2026-12-20");
        CanonicalString canonical = env.canonical("GET", Canonicalizer.path(r2.get("rawPath").asText()), query, new byte[0]);
        assertThat(canonical.text()).isEqualTo(r2.get("canonical").asText());
        assertThat(QmSecCrypto.sha256B64(canonical.text())).isEqualTo("rGsgn9tt8oT2Fooa67mynMXoaABYZJiRCgwltSbLO7o").isEqualTo(r2.get("canonicalSha256").asText());
        RSAPublicKey clientSign = QmSecTestSupport.publicKey("client-sign");
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical.bytes(), Base64Url.decode(r2.get("sig").asText()))).as("Web Crypto").isTrue();
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical.bytes(), Base64Url.decode(V.get("jca").get("r2.sig").asText()))).as("JCA").isTrue();
    }

    // ---------------------------------------------------------------- 17.4 S1: the response to R1 (the rest is in ResponseSealerTest)

    @Test
    void s1_canonicalStringAadAndAesGcmAreReproducedAndSignaturesVerify() {
        JsonNode s1 = V.get("s1"), r1 = V.get("r1");
        byte[] ek = Base64Url.decode(s1.get("ek").asText());
        byte[] ct = Base64Url.decode(s1.get("ct").asText());
        CanonicalString canonical = CanonicalString.response(QmSec.ALG_ENCRYPTED, V.get("srvSignKid").asText(), V.get("cliSigKid").asText(), V.get("cliEncKid").asText(),
                "PUT", Canonicalizer.path(r1.get("rawPath").asText()), Canonicalizer.query(""), s1.get("ts").asText(), s1.get("respId").asText(), r1.get("rid").asText(),
                s1.get("status").asInt(), s1.get("ctype").asText(), QmSecCrypto.sha256B64(ek), s1.get("iv").asText(), QmSecCrypto.sha256B64(ct));
        assertThat(canonical.text()).isEqualTo(s1.get("canonical").asText());
        assertThat(QmSecCrypto.sha256B64(canonical.text())).isEqualTo("DJZq88fapPTy5SmfJM68x6VUHyP7BvnmGtdbnSvZJ9o");
        assertThat(QmSecCrypto.sha256B64(canonical.aad())).isEqualTo("yb-aqNJzwJ_0DFG7wZS3xkZALWEywMGTqxUa6kRfpJU").isEqualTo(s1.get("aadSha256").asText());
        byte[] aesKey = Base64Url.decode(s1.get("aesKey").asText());
        assertThat(hex(QmSecCrypto.aesGcmEncrypt(aesKey, Base64Url.decode(s1.get("iv").asText()), canonical.aad(), Base64Url.decode(s1.get("plaintext").asText()))))
                .isEqualTo(s1.get("ctHex").asText());
        RSAPublicKey serverSign = QmSecTestSupport.publicKey("server-sign");
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(s1.get("sig").asText()))).as("Web Crypto").isTrue();
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(V.get("jca").get("s1.sig").asText()))).as("JCA").isTrue();
        RSAPrivateCrtKey clientEnc = QmSecTestSupport.privateKey("client-enc");
        assertThat(QmSecCrypto.oaepUnwrap(clientEnc, ek)).as("Web Crypto wrap").isEqualTo(aesKey);
        assertThat(QmSecCrypto.oaepUnwrap(clientEnc, Base64Url.decode(V.get("jca").get("s1.ek").asText()))).as("JCA wrap").isEqualTo(aesKey);
        assertThat(QmSecCrypto.aesGcmDecrypt(aesKey, Base64Url.decode(s1.get("iv").asText()), canonical.aad(), ct)).isEqualTo(Base64Url.decode(s1.get("plaintext").asText()));
    }

    // ---------------------------------------------------------------- 17.5 P1: registration proof of possession

    @Test
    void p1_proofOfPossessionStringIsReproducedAndTheSignatureAndEncProofVerify() {
        JsonNode p1 = V.get("p1");
        CanonicalString pop = CanonicalString.proofOfPossession("REGISTER", p1.get("challengeId").asText(), p1.get("challenge").asText(), null,
                V.get("cliSigKid").asText(), RsaKeys.spkiSha256(QmSecTestSupport.spki("client-sign")), V.get("cliEncKid").asText(),
                RsaKeys.spkiSha256(QmSecTestSupport.spki("client-enc")));
        assertThat(pop.text()).isEqualTo(p1.get("canonical").asText());
        assertThat(QmSecCrypto.sha256B64(pop.text())).isEqualTo("8TDrZwGmyl-9TlNFZc4yenbzw7adp04Ejk--8aG4sME").isEqualTo(p1.get("canonicalSha256").asText());
        RSAPublicKey clientSign = QmSecTestSupport.publicKey("client-sign");
        assertThat(QmSecCrypto.pssVerify(clientSign, pop.bytes(), Base64Url.decode(p1.get("sig").asText()))).as("Web Crypto").isTrue();
        assertThat(QmSecCrypto.pssVerify(clientSign, pop.bytes(), Base64Url.decode(V.get("jca").get("p1.sig").asText()))).as("JCA").isTrue();
        assertThat(Base64Url.encode(QmSecCrypto.oaepUnwrap(QmSecTestSupport.privateKey("client-enc"), Base64Url.decode(p1.get("encProof").asText()))))
                .isEqualTo(p1.get("encProofSecret").asText()).isEqualTo("YGFiY2RlZmdoaWprbG1ub3BxcnN0dXZ3eHl6e3x9fn8");
        assertThatThrownBy(() -> CanonicalString.proofOfPossession("LOGIN", "a", "b", null, "c", "d", "e", "f")).isInstanceOf(SecException.class);
        assertThat(CanonicalString.proofOfPossession("ROTATE", "a", "b", "dev-1", "c", "d", "e", "f").lines().get(4)).isEqualTo("dev-1");
    }

    // ---------------------------------------------------------------- negative cases

    @Test
    void tamperedAadTagCiphertextOrKeyAreRefusedWithTheSingleDecryptCode() {
        JsonNode r1 = V.get("r1");
        byte[] key = Base64Url.decode(r1.get("aesKey").asText());
        byte[] iv = Base64Url.decode(r1.get("iv").asText());
        byte[] aad = utf8(r1.get("aad").asText());
        byte[] ct = Base64Url.decode(r1.get("ct").asText());

        assertDecryptFails(key, iv, utf8(r1.get("aad").asText().replace("PUT", "GET")), ct);                 // the method is in the AAD
        assertDecryptFails(key, iv, utf8(r1.get("aad").asText().replace("402", "403")), ct);                 // so is the path
        byte[] badTag = ct.clone();
        badTag[badTag.length - 1] ^= 1;
        assertDecryptFails(key, iv, aad, badTag);
        byte[] badBody = ct.clone();
        badBody[0] ^= 1;
        assertDecryptFails(key, iv, aad, badBody);
        byte[] otherIv = iv.clone();
        otherIv[0] ^= 1;
        assertDecryptFails(key, otherIv, aad, ct);
        byte[] otherKey = key.clone();
        otherKey[31] ^= 1;
        assertDecryptFails(otherKey, iv, aad, ct);
        assertDecryptFails(Arrays.copyOf(key, 16), iv, aad, ct);                                           // not an AES-256 key
        assertDecryptFails(key, Arrays.copyOf(iv, 8), aad, ct);                                            // not a 96-bit IV
        assertDecryptFails(key, iv, aad, Arrays.copyOf(ct, 10));                                           // shorter than the tag
    }

    private static void assertDecryptFails(byte[] key, byte[] iv, byte[] aad, byte[] ct) {
        assertThatThrownBy(() -> QmSecCrypto.aesGcmDecrypt(key, iv, aad, ct)).isInstanceOfSatisfying(SecException.class,
                e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_DECRYPT_FAILED));
    }

    @Test
    void decryptPayloadGivesOneCodeForEveryFailureKind() {
        JsonNode r1 = V.get("r1");
        RSAPrivateCrtKey serverEnc = QmSecTestSupport.privateKey("server-enc");
        byte[] ek = Base64Url.decode(r1.get("ek").asText()), iv = Base64Url.decode(r1.get("iv").asText());
        byte[] aad = utf8(r1.get("aad").asText()), ct = Base64Url.decode(r1.get("ct").asText());
        byte[] garbageEk = ek.clone();
        garbageEk[5] ^= 0x55;
        byte[] wrongLengthKey = QmSecCrypto.oaepWrap(QmSecTestSupport.publicKey("server-enc"), new byte[16]);
        byte[] tagBad = ct.clone();
        tagBad[tagBad.length - 2] ^= 1;
        for (Runnable bad : List.<Runnable>of(
                () -> QmSecCrypto.decryptPayload(serverEnc, garbageEk, iv, aad, ct),                       // OAEP padding failure
                () -> QmSecCrypto.decryptPayload(serverEnc, wrongLengthKey, iv, aad, ct),                  // unwraps to 16 bytes
                () -> QmSecCrypto.decryptPayload(QmSecTestSupport.privateKey("server-sign"), ek, iv, aad, ct), // wrapped to another key
                () -> QmSecCrypto.decryptPayload(serverEnc, ek, iv, aad, tagBad),                          // GCM tag
                () -> QmSecCrypto.decryptPayload(serverEnc, ek, new byte[5], aad, ct))) {                  // IV length
            assertThatThrownBy(bad::run).isInstanceOfSatisfying(SecException.class, e -> {
                assertThat(e.secCode()).isEqualTo(SecCode.SEC_DECRYPT_FAILED);
                assertThat(e.status().value()).isEqualTo(400);
                assertThat(e.code()).isEqualTo("SEC_DECRYPT_FAILED");
                assertThat(e.getMessage()).isEqualTo(SecCode.SEC_DECRYPT_FAILED.message());
            });
        }
    }

    @Test
    void javasDefaultOaepParametersCannotUnwrapTheSpecWrapSoTheExplicitSpecIsMandatory() throws Exception {
        // "RSA/ECB/OAEPWithSHA-256AndMGF1Padding" uses MGF1 with SHA-1; the wrap of the spec uses MGF1-SHA-256, so this must fail
        Cipher defaultOaep = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        defaultOaep.init(Cipher.DECRYPT_MODE, QmSecTestSupport.privateKey("server-enc"));
        byte[] ek = Base64Url.decode(V.get("r1").get("ek").asText());
        assertThatThrownBy(() -> defaultOaep.doFinal(ek)).isInstanceOf(java.security.GeneralSecurityException.class);
        // and the other way: a wrap made with Java's defaults is not accepted by our unwrap
        Cipher wrap = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        wrap.init(Cipher.ENCRYPT_MODE, QmSecTestSupport.publicKey("server-enc"));
        byte[] weak = wrap.doFinal(new byte[32]);
        assertThatThrownBy(() -> QmSecCrypto.oaepUnwrap(QmSecTestSupport.privateKey("server-enc"), weak)).isInstanceOfSatisfying(SecException.class,
                e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_DECRYPT_FAILED));
        // and a plain SHA-1 OAEP wrap
        Cipher sha1 = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        sha1.init(Cipher.ENCRYPT_MODE, QmSecTestSupport.publicKey("server-enc"));
        byte[] sha1Wrap = sha1.doFinal(new byte[32]);
        assertThatThrownBy(() -> QmSecCrypto.oaepUnwrap(QmSecTestSupport.privateKey("server-enc"), sha1Wrap)).isInstanceOf(SecException.class);
    }

    @Test
    void pssWithAnotherSaltLengthOrAnotherKeyOrAnotherMessageDoesNotVerify() throws Exception {
        RSAPublicKey clientSign = QmSecTestSupport.publicKey("client-sign");
        byte[] canonical = utf8(V.get("r1").get("canonical").asText());
        // a signature with salt length 20 (the SHA-1 digest size) must not verify under PS256 with salt 32
        java.security.Signature s = java.security.Signature.getInstance("RSASSA-PSS");
        s.setParameter(new java.security.spec.PSSParameterSpec("SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec.SHA256, 20, 1));
        s.initSign(QmSecTestSupport.privateKey("client-sign"));
        s.update(canonical);
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, s.sign())).isFalse();
        byte[] good = Base64Url.decode(V.get("r1").get("sig").asText());
        assertThat(QmSecCrypto.pssVerify(QmSecTestSupport.publicKey("server-sign"), canonical, good)).as("other key").isFalse();
        assertThat(QmSecCrypto.pssVerify(clientSign, utf8(V.get("r1").get("canonical").asText().replace("PUT", "GET")), good)).as("other message").isFalse();
        byte[] flipped = good.clone();
        flipped[10] ^= 1;
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, flipped)).isFalse();
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, Arrays.copyOf(good, 383))).as("short").isFalse();
        assertThat(QmSecCrypto.pssVerify(clientSign, canonical, null)).isFalse();
    }

    @Test
    void aChangedCanonicalLineBreaksTheSignatureAndAWrongKeyIdChangesTheString() {
        JsonNode r1 = V.get("r1");
        RequestEnvelope env = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r1Headers(V)));
        byte[] body = Base64Url.decode(r1.get("ct").asText());
        RSAPublicKey clientSign = QmSecTestSupport.publicKey("client-sign");
        String path = Canonicalizer.path(r1.get("rawPath").asText());
        // real request lines 7 to 9 are rebuilt from the HTTP request: a sealed call sent to another method, path or query does not verify (TC-05)
        for (CanonicalString other : List.of(env.canonical("POST", path, "-", body), env.canonical("PUT", "/api/attempts/91/answers/403", "-", body),
                env.canonical("PUT", path, "a=1", body))) {
            assertThat(QmSecCrypto.pssVerify(clientSign, other.bytes(), env.sig())).isFalse();
        }
        // a different body (ciphertext) changes line 17
        byte[] tampered = body.clone();
        tampered[3] ^= 1;
        assertThat(QmSecCrypto.pssVerify(clientSign, env.canonical("PUT", path, "-", tampered).bytes(), env.sig())).isFalse();
        // a wrong server key id (line 4) and a wrong client key id (line 5) change the string
        Map<String, String> h = QmSecTestSupport.r1Headers(V);
        h.put(QmSecHeaders.KID, "srv-enc-2026-12-02");
        assertThat(QmSecCrypto.pssVerify(clientSign, RequestEnvelope.parse(QmSecTestSupport.headers(h)).canonical("PUT", path, "-", body).bytes(), env.sig())).isFalse();
        h = QmSecTestSupport.r1Headers(V);
        h.put(QmSecHeaders.CKID, "dev-sig-AAAAAAAAAAAAAAAAAAAAAA");
        assertThat(QmSecCrypto.pssVerify(clientSign, RequestEnvelope.parse(QmSecTestSupport.headers(h)).canonical("PUT", path, "-", body).bytes(), env.sig())).isFalse();
        // a response string is another signature context: the request signature does not verify as a response (direction line)
        CanonicalString res = CanonicalString.response(QmSec.ALG_ENCRYPTED, "srv-sign-2026-12-01", V.get("cliSigKid").asText(), V.get("cliEncKid").asText(), "PUT", path, "-",
                r1.get("ts").asText(), r1.get("rid").asText(), r1.get("rid").asText(), 200, "application/json", "a", "b", "c");
        assertThat(QmSecCrypto.pssVerify(clientSign, res.bytes(), env.sig())).isFalse();
    }

    @Test
    void canonicalLinesMustBePrintableAsciiAndNotEmpty() {
        String ok = V.get("cliSigKid").asText();
        for (String bad : new String[]{"", "caf\u00e9", "a\nb", "a\rb", "tab\t", "\u007f"}) {
            assertThatThrownBy(() -> CanonicalString.request(QmSec.ALG_SIGN_ONLY, null, ok, null, "GET", "/api/x", "-", "1797760800123", "EBESExQVFhcYGRobHB0eHw",
                    "9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f", null, bad, null, null, QmSec.EMPTY_BODY_HASH)).as("[" + bad + "]")
                    .isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
        }
    }

    @Test
    void theAadIsOnlyDefinedForTheSeventeenLineStrings() {
        CanonicalString pop = CanonicalString.proofOfPossession("REGISTER", "a", "b", null, "c", "d", "e", "f");
        assertThatThrownBy(pop::aad).isInstanceOf(IllegalStateException.class);
    }
}
