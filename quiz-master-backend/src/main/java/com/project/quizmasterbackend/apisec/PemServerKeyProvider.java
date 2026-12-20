package com.project.quizmasterbackend.apisec;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The key ring (spec 8.2) over keys loaded from PEM files. Per use, the newest key id is ACTIVE; every older key is RETIRING until
 * {@code retiringDays} (7) after the day the next newer key was created, then RETIRED (not offered, not accepted). Created and expiry dates come
 * from the key id (srv-enc-2026-12-01 was created 2026-12-01; encryption keys live 90 days, signing keys one year). Status is computed from the
 * clock on every call, so a key retires without a restart.
 */
public final class PemServerKeyProvider implements ServerKeyProvider {

    public static final int RETIRING_DAYS = 7;

    private final List<ServerKey> enc;
    private final List<ServerKey> sig;
    private final Clock clock;

    /** @param keys all loaded keys, of both uses (at least one of each) */
    public PemServerKeyProvider(List<ServerKey> keys, Clock clock) {
        this.enc = sorted(keys, KeyUse.ENC);
        this.sig = sorted(keys, KeyUse.SIG);
        this.clock = clock;
        if (enc.isEmpty() || sig.isEmpty()) throw new IllegalArgumentException("a key ring needs at least one encryption key and one signing key");
    }

    private static List<ServerKey> sorted(List<ServerKey> keys, KeyUse use) {
        List<ServerKey> out = new ArrayList<>(keys.stream().filter(k -> k.use() == use).toList());
        out.sort(Comparator.comparing(ServerKey::kid));
        return out;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public ServerKey currentEncKey() {
        return enc.get(enc.size() - 1);
    }

    @Override
    public ServerKey currentSignKey() {
        return sig.get(sig.size() - 1);
    }

    @Override
    public Optional<ServerKey> encKey(String kid) {
        return find(enc, kid);
    }

    @Override
    public Optional<ServerKey> signKey(String kid) {
        return find(sig, kid);
    }

    @Override
    public List<ServerKeyInfo> publicKeys() {
        List<ServerKeyInfo> out = new ArrayList<>();
        for (List<ServerKey> list : List.of(enc, sig)) {
            for (int i = list.size() - 1; i >= 0; i--) {
                ServerKeyStatus status = statusOf(list, i);
                if (status == ServerKeyStatus.RETIRED) continue;
                ServerKey k = list.get(i);
                out.add(new ServerKeyInfo(k.kid(), k.use().json(), k.use().alg(), QmSec.RSA_BITS, Base64Url.encode(k.spki()), status.name(),
                        k.createdAt().toString(), k.expiresAt().toString()));
            }
        }
        return out;
    }

    /** The status of a key at the clock's today: RETIRED for an unknown id. */
    public ServerKeyStatus status(String kid) {
        for (List<ServerKey> list : List.of(enc, sig)) {
            for (int i = 0; i < list.size(); i++) if (list.get(i).kid().equals(kid)) return statusOf(list, i);
        }
        return ServerKeyStatus.RETIRED;
    }

    private Optional<ServerKey> find(List<ServerKey> list, String kid) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).kid().equals(kid)) {
                return statusOf(list, i) == ServerKeyStatus.RETIRED ? Optional.empty() : Optional.of(list.get(i));
            }
        }
        return Optional.empty();
    }

    private ServerKeyStatus statusOf(List<ServerKey> list, int index) {
        if (index == list.size() - 1) return ServerKeyStatus.ACTIVE;
        LocalDate until = list.get(index + 1).createdAt().plusDays(RETIRING_DAYS);
        return LocalDate.now(clock).isAfter(until) ? ServerKeyStatus.RETIRED : ServerKeyStatus.RETIRING;
    }

    /** Every loaded key regardless of status (start-up checks and logs). */
    public List<ServerKey> allKeys() {
        List<ServerKey> all = new ArrayList<>(enc);
        all.addAll(sig);
        return all;
    }
}
