package ma.uca.code212.comptes;

/** Inscription refusée : un compte existe déjà avec cette adresse (HTTP 409). */
public final class EmailDejaUtiliseException extends RuntimeException {
    public EmailDejaUtiliseException(String email) {
        super("Un compte existe déjà avec l'adresse " + email + ". Connectez-vous.");
    }
}
