package ma.uca.code212.web;

/** L'utilisateur est connecté mais son rôle ne permet pas l'action (HTTP 403). */
public final class AccesRefuseException extends RuntimeException {
    public AccesRefuseException(String message) {
        super(message);
    }
}
