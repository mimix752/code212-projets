package ma.uca.code212.comptes;

/**
 * Connexion refusée (HTTP 401). Le message ne dit pas si l'adresse existe, pour ne pas
 * permettre de deviner les comptes.
 */
public final class IdentifiantsInvalidesException extends RuntimeException {
    public IdentifiantsInvalidesException() {
        super("Adresse ou mot de passe incorrect.");
    }
}
