package ma.uca.code212.web;

/** La requête n'est pas authentifiée (HTTP 401). */
public final class NonConnecteException extends RuntimeException {
    public NonConnecteException(String message) {
        super(message);
    }
}
