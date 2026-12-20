package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.RSAKeyGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Key ring start-up (16.2): PEM files from a folder, strict key checks, fail-fast messages, rotation states. */
class ServerKeyLoaderTest {

    static final Clock DEC_2026 = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC);

    static KeyPair rsa2048, rsa3072Exp65539, pss3072, freshEnc, freshSign;

    @BeforeAll
    static void generate() throws Exception {
        rsa2048 = rsa(2048, RSAKeyGenParameterSpec.F4);
        rsa3072Exp65539 = rsa(3072, BigInteger.valueOf(65539));
        KeyPairGenerator pss = KeyPairGenerator.getInstance("RSASSA-PSS");
        pss.initialize(new RSAKeyGenParameterSpec(3072, RSAKeyGenParameterSpec.F4));
        pss3072 = pss.generateKeyPair();
        freshEnc = rsa(3072, RSAKeyGenParameterSpec.F4);
        freshSign = rsa(3072, RSAKeyGenParameterSpec.F4);
    }

    static KeyPair rsa(int bits, BigInteger exponent) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(new RSAKeyGenParameterSpec(bits, exponent));
        return g.generateKeyPair();
    }

    static String pkcs8Pem(byte[] der) {
        return "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der) + "\n-----END PRIVATE KEY-----\n";
    }

    static void put(Path dir, String name, String text) throws IOException {
        Files.writeString(dir.resolve(name), text, StandardCharsets.US_ASCII);
    }

    /** A folder with the TEST ONLY server keys under the vector key ids. */
    static Path testKeyDir(Path dir) throws IOException {
        put(dir, "srv-enc-2026-12-01.pem", QmSecTestSupport.pem("server-enc", "private"));
        put(dir, "srv-sign-2026-12-01.pem", QmSecTestSupport.pem("server-sign", "private"));
        return dir;
    }

    static void assertFails(Path dir, boolean allowTest, String... messageParts) {
        assertThatThrownBy(() -> ServerKeyLoader.load(dir, allowTest, DEC_2026)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("key ring").satisfies(e -> {
                    for (String part : messageParts) assertThat(e.getMessage()).contains(part);
                });
    }

    @Test
    void loadsAnEncryptionAndASigningKeyAndListsOnlyPublicKeys(@TempDir Path dir) throws Exception {
        PemServerKeyProvider ring = ServerKeyLoader.load(testKeyDir(dir), true, DEC_2026);
        assertThat(ring.available()).isTrue();
        assertThat(ring.currentEncKey().kid()).isEqualTo("srv-enc-2026-12-01");
        assertThat(ring.currentSignKey().kid()).isEqualTo("srv-sign-2026-12-01");
        assertThat(ring.currentEncKey().spkiSha256()).isEqualTo("X5iCTr_a9PwdqeocM3_xjTHnsVAjvfmI1K8GDxGUcEM");
        assertThat(ring.currentSignKey().spkiSha256()).isEqualTo("RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE");

        List<ServerKeyInfo> keys = ring.publicKeys();
        assertThat(keys).hasSize(2);
        ServerKeyInfo enc = keys.get(0), sig = keys.get(1);
        assertThat(enc.kid()).isEqualTo("srv-enc-2026-12-01");
        assertThat(enc.use()).isEqualTo("enc");
        assertThat(enc.alg()).isEqualTo("RSA-OAEP-256");
        assertThat(enc.bits()).isEqualTo(3072);
        assertThat(enc.status()).isEqualTo("ACTIVE");
        assertThat(enc.createdAt()).isEqualTo("2026-12-01");
        assertThat(enc.expiresAt()).isEqualTo("2027-03-01");                              // spec 8.1 example: 90 days
        assertThat(Base64Url.decode(enc.spki())).isEqualTo(QmSecTestSupport.spki("server-enc"));
        assertThat(sig.kid()).isEqualTo("srv-sign-2026-12-01");
        assertThat(sig.use()).isEqualTo("sig");
        assertThat(sig.alg()).isEqualTo("PS256");
        assertThat(sig.expiresAt()).isEqualTo("2027-12-01");                              // spec 8.1 example: one year
        assertThat(Base64Url.decode(sig.spki())).isEqualTo(QmSecTestSupport.spki("server-sign"));
    }

    @Test
    void theKeySetNeverContainsPrivateKeyMaterial(@TempDir Path dir) throws Exception {
        PemServerKeyProvider ring = ServerKeyLoader.load(testKeyDir(dir), true, DEC_2026);
        String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(ring.publicKeys());
        String privateBody = QmSecTestSupport.pem("server-enc", "private").replaceAll("-----[A-Z ]+-----|\\s", "");
        assertThat(json).doesNotContain(privateBody.substring(100, 160)).doesNotContain("PRIVATE").doesNotContain("\"d\"");
        assertThat(ring.currentEncKey().toString()).isEqualTo("ServerKey[srv-enc-2026-12-01]");
    }

    @Test
    void theKeysWorkForTheWholeSuite(@TempDir Path dir) throws Exception {
        PemServerKeyProvider ring = ServerKeyLoader.load(testKeyDir(dir), true, DEC_2026);
        byte[] aes = QmSecCrypto.randomBytes(32);
        assertThat(QmSecCrypto.oaepUnwrap(ring.currentEncKey().privateKey(), QmSecCrypto.oaepWrap(ring.currentEncKey().publicKey(), aes))).isEqualTo(aes);
        byte[] sig = QmSecCrypto.pssSign(ring.currentSignKey().privateKey(), new byte[]{1, 2, 3});
        assertThat(QmSecCrypto.pssVerify(ring.currentSignKey().publicKey(), new byte[]{1, 2, 3}, sig)).isTrue();
        assertThat(ring.encKey("srv-enc-2026-12-01")).isPresent();
        assertThat(ring.signKey("srv-sign-2026-12-01")).isPresent();
        assertThat(ring.encKey("srv-sign-2026-12-01")).as("a signing key id is not an encryption key").isEmpty();
        assertThat(ring.signKey("srv-enc-2026-12-01")).isEmpty();
        assertThat(ring.encKey("srv-enc-2026-12-99")).isEmpty();
        assertThat(ring.encKey(null)).isEmpty();
    }

    @Test
    void thePublishedTestOnlyKeysAreRefusedUnlessTheTestFlagIsSet(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        assertFails(dir, false, "TEST ONLY", "srv-enc-2026-12-01.pem");
        assertThat(ServerKeyLoader.load(dir, true, DEC_2026).available()).isTrue();
    }

    @Test
    void aMissingFolderOrPathIsRefusedWithAClearMessage(@TempDir Path dir) {
        assertThatThrownBy(() -> ServerKeyLoader.load(null, false, DEC_2026)).isInstanceOf(IllegalStateException.class).hasMessageContaining("key-dir").hasMessageContaining("SECURITY_API_KEY_DIR");
        assertThatThrownBy(() -> ServerKeyLoader.load(Path.of(""), false, DEC_2026)).isInstanceOf(IllegalStateException.class).hasMessageContaining("key-dir");
        assertFails(dir.resolve("nope"), false, "does not exist");
        assertFails(dir, false, "no encryption key");
    }

    @Test
    void bothAnEncryptionAndASigningKeyAreRequired(@TempDir Path dir) throws Exception {
        put(dir, "srv-enc-2026-12-01.pem", QmSecTestSupport.pem("server-enc", "private"));
        assertFails(dir, true, "no signing key");
        Files.delete(dir.resolve("srv-enc-2026-12-01.pem"));
        put(dir, "srv-sign-2026-12-01.pem", QmSecTestSupport.pem("server-sign", "private"));
        assertFails(dir, true, "no encryption key");
    }

    @Test
    void aKeyThatIsNot3072BitsOrNotExponent65537OrNotRsaEncryptionIsRefused(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        put(dir, "srv-enc-2026-12-01.pem", pkcs8Pem(rsa2048.getPrivate().getEncoded()));
        assertFails(dir, true, "srv-enc-2026-12-01.pem", "3072");
        put(dir, "srv-enc-2026-12-01.pem", pkcs8Pem(rsa3072Exp65539.getPrivate().getEncoded()));
        assertFails(dir, true, "65537");
        put(dir, "srv-enc-2026-12-01.pem", pkcs8Pem(pss3072.getPrivate().getEncoded()));
        assertFails(dir, true, "rsaEncryption");
    }

    @Test
    void encryptedPkcs1AndGarbageFilesAreRefused(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        put(dir, "srv-enc-2026-12-01.pem", "-----BEGIN ENCRYPTED PRIVATE KEY-----\nAAAA\n-----END ENCRYPTED PRIVATE KEY-----\n");
        assertFails(dir, true, "encrypted", "srv-enc-2026-12-01.pem");
        put(dir, "srv-enc-2026-12-01.pem", "-----BEGIN RSA PRIVATE KEY-----\nAAAA\n-----END RSA PRIVATE KEY-----\n");
        assertFails(dir, true, "PKCS#1");
        put(dir, "srv-enc-2026-12-01.pem", "hello");
        assertFails(dir, true, "srv-enc-2026-12-01.pem");
        put(dir, "srv-enc-2026-12-01.pem", "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n");
        assertFails(dir, true, "srv-enc-2026-12-01.pem");
        put(dir, "srv-enc-2026-12-01.pem", QmSecTestSupport.pem("server-enc", "public"));
        assertFails(dir, true, "PRIVATE KEY");
    }

    @Test
    void theEncryptionKeyAndTheSigningKeyMustBeDifferentKeyPairs(@TempDir Path dir) throws Exception {
        put(dir, "srv-enc-2026-12-01.pem", QmSecTestSupport.pem("server-enc", "private"));
        put(dir, "srv-sign-2026-12-01.pem", QmSecTestSupport.pem("server-enc", "private"));
        assertFails(dir, true, "must be different key pairs");
    }

    @Test
    void theSameKeyUnderTwoIdsOfOneUseIsRefused(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        put(dir, "srv-enc-2027-03-01.pem", QmSecTestSupport.pem("server-enc", "private"));
        assertFails(dir, true, "same key pair");
    }

    @Test
    void keyIdsAreCheckedAgainstTheFileName(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        for (String bad : new String[]{"server-enc.pem", "srv-enc-2026-12.pem", "srv-enc-2026-13-01.pem", "srv-enc-2026-12-00.pem", "srv-foo-2026-12-01.pem", "srv-enc-26-12-01.pem"}) {
            put(dir, bad, QmSecTestSupport.pem("server-enc", "private"));
            assertFails(dir, true, bad);
            Files.delete(dir.resolve(bad));
        }
        put(dir, "README.txt", "not a key");                                                    // other files are ignored
        put(dir, "srv-enc-2026-12-01.pem.bak", "x");
        assertThat(ServerKeyLoader.load(dir, true, DEC_2026).available()).isTrue();
    }

    @Test
    void rotationNewestIsActiveOlderIsRetiringForSevenDaysThenRetired(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        put(dir, "srv-enc-2027-03-01.pem", pkcs8Pem(freshEnc.getPrivate().getEncoded()));
        put(dir, "srv-sign-2027-12-01.pem", pkcs8Pem(freshSign.getPrivate().getEncoded()));

        PemServerKeyProvider onTheDay = ServerKeyLoader.load(dir, true, clock("2027-03-01T08:00:00Z"));
        assertThat(onTheDay.currentEncKey().kid()).isEqualTo("srv-enc-2027-03-01");
        assertThat(onTheDay.currentSignKey().kid()).isEqualTo("srv-sign-2027-12-01");
        assertThat(onTheDay.status("srv-enc-2026-12-01")).isEqualTo(ServerKeyStatus.RETIRING);
        assertThat(onTheDay.status("srv-enc-2027-03-01")).isEqualTo(ServerKeyStatus.ACTIVE);
        assertThat(onTheDay.encKey("srv-enc-2026-12-01")).as("a retiring key still unwraps").isPresent();
        assertThat(onTheDay.publicKeys()).extracting(ServerKeyInfo::kid, ServerKeyInfo::status).containsExactly(
                org.assertj.core.groups.Tuple.tuple("srv-enc-2027-03-01", "ACTIVE"), org.assertj.core.groups.Tuple.tuple("srv-enc-2026-12-01", "RETIRING"),
                org.assertj.core.groups.Tuple.tuple("srv-sign-2027-12-01", "ACTIVE"), org.assertj.core.groups.Tuple.tuple("srv-sign-2026-12-01", "RETIRING"));
        // the signing key of 2026 is "retiring" only because a newer signing key exists (created 2027-12-01), which is in the future of this clock day:
        // keys whose successor does not exist yet are not retired by date; here the successor exists, so 2026 is RETIRING until 2027-12-08

        assertThat(ServerKeyLoader.load(dir, true, clock("2027-03-08T23:59:00Z")).encKey("srv-enc-2026-12-01")).as("day 7 still retiring").isPresent();
        PemServerKeyProvider after = ServerKeyLoader.load(dir, true, clock("2027-03-09T00:00:00Z"));
        assertThat(after.status("srv-enc-2026-12-01")).isEqualTo(ServerKeyStatus.RETIRED);
        assertThat(after.encKey("srv-enc-2026-12-01")).as("retired: unknown kid").isEmpty();
        assertThat(after.publicKeys()).extracting(ServerKeyInfo::kid).doesNotContain("srv-enc-2026-12-01").contains("srv-enc-2027-03-01");
        assertThat(after.status("srv-enc-9999-01-01")).isEqualTo(ServerKeyStatus.RETIRED);
    }

    @Test
    void anExpiredActiveKeyStillWorksAndOnlyWarns(@TempDir Path dir) throws Exception {
        testKeyDir(dir);
        PemServerKeyProvider late = ServerKeyLoader.load(dir, true, clock("2027-06-01T00:00:00Z"));      // the encryption key passed its 90 days
        assertThat(late.currentEncKey().kid()).isEqualTo("srv-enc-2026-12-01");
        assertThat(late.status("srv-enc-2026-12-01")).isEqualTo(ServerKeyStatus.ACTIVE);
    }

    @Test
    void theDisabledProviderHasNoKeys() {
        ServerKeyProvider off = ServerKeyProvider.disabled();
        assertThat(off.available()).isFalse();
        assertThat(off.publicKeys()).isEmpty();
        assertThat(off.encKey("srv-enc-2026-12-01")).isEmpty();
        assertThatThrownBy(off::currentSignKey).isInstanceOf(IllegalStateException.class);
    }

    static Clock clock(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);
    }
}
