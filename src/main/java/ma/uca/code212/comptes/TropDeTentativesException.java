package ma.uca.code212.comptes;

/** Trop d'échecs de connexion récents pour une adresse (HTTP 429). */
public final class TropDeTentativesException extends RuntimeException {
    public TropDeTentativesException(long minutes) {
        super("Trop de tentatives. Réessayez dans " + minutes + " min.");
    }
}
