package ma.uca.code212.comptes;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sessions du navigateur : un jeton aléatoire de 256 bits, gardé dans un cookie HttpOnly.
 * Elles sont en mémoire : un redémarrage du service déconnecte tout le monde.
 */
public final class Sessions {
    public static final Duration DUREE = Duration.ofHours(8);
    private static final SecureRandom HASARD = new SecureRandom();

    private record Session(long utilisateurId, Instant expireLe) {}

    private final Map<String, Session> parJeton = new ConcurrentHashMap<>();
    private final Clock horloge;

    public Sessions(Clock horloge) {
        this.horloge = horloge;
    }

    public Sessions() {
        this(Clock.systemUTC());
    }

    public String ouvrir(Utilisateur u) {
        byte[] octets = new byte[32];
        HASARD.nextBytes(octets);
        String jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        parJeton.put(jeton, new Session(u.id(), horloge.instant().plus(DUREE)));
        nettoyer();
        return jeton;
    }

    public Optional<Long> utilisateur(String jeton) {
        if (jeton == null) {
            return Optional.empty();
        }
        var s = parJeton.get(jeton);
        if (s == null) {
            return Optional.empty();
        }
        if (!horloge.instant().isBefore(s.expireLe())) {
            parJeton.remove(jeton);
            return Optional.empty();
        }
        return Optional.of(s.utilisateurId());
    }

    public void fermer(String jeton) {
        if (jeton != null) {
            parJeton.remove(jeton);
        }
    }

    private void nettoyer() {
        Instant maintenant = horloge.instant();
        parJeton.values().removeIf(s -> !maintenant.isBefore(s.expireLe()));
    }
}
