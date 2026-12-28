package ma.uca.code212.soumissions;

/**
 * Une règle du parcours refuse l'action dans l'état actuel de la version (mauvais statut, résultat
 * contradictoire, image non attestée, label déjà attribué…). L'API la traduit en HTTP 409.
 */
public class TransitionRefuseeException extends RuntimeException {
    public TransitionRefuseeException(String message) {
        super(message);
    }
}
