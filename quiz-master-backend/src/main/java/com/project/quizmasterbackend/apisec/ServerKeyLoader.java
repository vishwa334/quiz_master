package com.project.quizmasterbackend.apisec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Loads the server key ring from a folder (16.2, decision Q8 A). One file per key pair, named after the key id: {@code srv-enc-2026-12-01.pem},
 * {@code srv-sign-2026-12-01.pem}. Each file holds one PKCS#8 private key ("BEGIN PRIVATE KEY"); the public key is derived from it. The folder is
 * outside Git and never in the database. To rotate, add a file with a newer id; the older one becomes RETIRING for 7 days, then drop its file.
 *
 * <p>Start-up checks (any failure stops the application with a message that names the file, never the key): exactly 3072-bit RSA with exponent
 * 65537 and the rsaEncryption algorithm, an unencrypted PKCS#8 file, a valid key id that matches the file name, a sign and verify and a wrap and
 * unwrap round trip, separate encryption and signing keys, no duplicated key, and no key that is one of the published TEST ONLY keys of the
 * protocol spec (unless {@code allowTestKeys} is set, which only the automated tests do).
 */
public final class ServerKeyLoader {

    private static final Logger log = LoggerFactory.getLogger(ServerKeyLoader.class);

    private ServerKeyLoader() {
    }

    public static PemServerKeyProvider load(Path dir, boolean allowTestKeys, Clock clock) {
        if (dir == null || dir.toString().isBlank()) {
            throw fail("security.api.enabled is true but security.api.key-dir (SECURITY_API_KEY_DIR) is not set. "
                    + "Point it at a folder outside the repository with srv-enc-YYYY-MM-NN.pem and srv-sign-YYYY-MM-NN.pem files.");
        }
        if (!Files.isDirectory(dir)) throw fail("the key folder does not exist or is not a folder: " + dir);
        List<ServerKey> keys = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".pem")) continue;
                keys.add(readKey(file, name.substring(0, name.length() - 4), allowTestKeys));
            }
        } catch (IOException e) {
            throw fail("cannot read the key folder " + dir + ": " + e.getClass().getSimpleName());
        }
        long encCount = keys.stream().filter(k -> k.use() == KeyUse.ENC).count();
        long sigCount = keys.stream().filter(k -> k.use() == KeyUse.SIG).count();
        if (encCount == 0) throw fail("no encryption key found in " + dir + " (expected a file like srv-enc-2026-12-01.pem)");
        if (sigCount == 0) throw fail("no signing key found in " + dir + " (expected a file like srv-sign-2026-12-01.pem)");
        checkSeparate(keys);
        PemServerKeyProvider ring = new PemServerKeyProvider(keys, clock);
        LocalDate today = LocalDate.now(clock);
        for (ServerKey k : List.of(ring.currentEncKey(), ring.currentSignKey())) {
            if (today.isAfter(k.expiresAt())) {
                log.warn("QMSEC_KEY_EXPIRED the active server key {} passed its planned end date {}: rotate it (add a newer key file)", k.kid(), k.expiresAt());
            }
        }
        log.info("QMSEC key ring loaded: encryption {} (active), signing {} (active), {} key(s) in total", ring.currentEncKey().kid(), ring.currentSignKey().kid(), keys.size());
        return ring;
    }

    private static ServerKey readKey(Path file, String kid, boolean allowTestKeys) {
        String where = "key file " + file.getFileName();
        if (!QmSec.SERVER_KEY_ID.matcher(kid).matches()) {
            throw fail(where + ": the file name must be a key id such as srv-enc-2026-12-01.pem or srv-sign-2026-12-01.pem");
        }
        int month = Integer.parseInt(kid.substring(kid.length() - 5, kid.length() - 3));
        int seq = Integer.parseInt(kid.substring(kid.length() - 2));
        int year = Integer.parseInt(kid.substring(kid.length() - 10, kid.length() - 6));
        if (month < 1 || month > 12 || seq < 1 || year < 2000) throw fail(where + ": the key id must be srv-(enc|sign)-YYYY-MM-NN with a real month and a sequence from 01");
        KeyUse use = kid.startsWith("srv-enc-") ? KeyUse.ENC : KeyUse.SIG;
        String text;
        try {
            text = Files.readString(file, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw fail(where + ": cannot be read (" + e.getClass().getSimpleName() + ")");
        }
        if (text.contains("ENCRYPTED PRIVATE KEY")) throw fail(where + ": an encrypted private key is not supported; use an unencrypted PKCS#8 file with permission 600");
        if (text.contains("BEGIN RSA PRIVATE KEY")) throw fail(where + ": PKCS#1 (BEGIN RSA PRIVATE KEY) is not supported; convert it with: openssl pkcs8 -topk8 -nocrypt");
        RSAPrivateCrtKey priv;
        try {
            priv = RsaKeys.parsePrivatePkcs8(RsaKeys.pemBody(text, "PRIVATE KEY"));
        } catch (IllegalArgumentException e) {
            throw fail(where + ": " + e.getMessage());
        }
        RSAPublicKey pub = RsaKeys.publicOf(priv);
        String fingerprint = RsaKeys.spkiSha256(pub.getEncoded());
        if (RsaKeys.TEST_ONLY_FINGERPRINTS.contains(fingerprint)) {
            if (!allowTestKeys) throw fail(where + ": this is one of the published TEST ONLY keys of the protocol spec and must never be used. Generate a new key pair.");
            log.warn("QMSEC key {} is a published TEST ONLY key (allowed only for automated tests)", kid);
        }
        selfTest(priv, pub, where);
        warnIfReadable(file);
        LocalDate created = LocalDate.of(year, month, 1);
        LocalDate expires = use == KeyUse.ENC ? created.plusDays(90) : created.plusYears(1);
        return new ServerKey(kid, use, priv, pub, created, expires);
    }

    /** A sign-and-verify and a wrap-and-unwrap round trip with the derived public key: proves the file holds a working key pair. */
    private static void selfTest(RSAPrivateCrtKey priv, RSAPublicKey pub, String where) {
        try {
            byte[] data = QmSecCrypto.randomBytes(32);
            if (!QmSecCrypto.pssVerify(pub, data, QmSecCrypto.pssSign(priv, data))) throw new IllegalStateException();
            byte[] aes = QmSecCrypto.randomBytes(QmSec.AES_KEY_BYTES);
            if (!java.util.Arrays.equals(aes, QmSecCrypto.oaepUnwrap(priv, QmSecCrypto.oaepWrap(pub, aes)))) throw new IllegalStateException();
        } catch (RuntimeException e) {
            throw fail(where + ": the key pair does not work (sign/verify or wrap/unwrap self-test failed)");
        }
    }

    private static void checkSeparate(List<ServerKey> keys) {
        Map<String, ServerKey> seen = new HashMap<>();
        for (ServerKey k : keys) {
            ServerKey other = seen.put(k.spkiSha256(), k);
            if (other != null) {
                throw fail(other.use() == k.use()
                        ? "the keys " + other.kid() + " and " + k.kid() + " are the same key pair"
                        : "the encryption key and the signing key must be different key pairs, but " + other.kid() + " and " + k.kid() + " are the same");
            }
        }
    }

    private static void warnIfReadable(Path file) {
        try {
            Set<PosixFilePermission> p = Files.getPosixFilePermissions(file);
            if (p.contains(PosixFilePermission.GROUP_READ) || p.contains(PosixFilePermission.OTHERS_READ)
                    || p.contains(PosixFilePermission.GROUP_WRITE) || p.contains(PosixFilePermission.OTHERS_WRITE)) {
                log.warn("QMSEC key file {} is readable by other users: set permission 600 (chmod 600)", file.getFileName());
            }
        } catch (UnsupportedOperationException | IOException ignored) {
            // not a POSIX file system (Windows): nothing to check
        }
    }

    private static IllegalStateException fail(String message) {
        return new IllegalStateException("Phase 16 security (qm-sec/1) key ring: " + message);
    }
}
