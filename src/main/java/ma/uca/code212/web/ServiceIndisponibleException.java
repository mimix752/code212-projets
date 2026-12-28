package ma.uca.code212.web;

/** La plateforme n'est pas configurée pour cette action (HTTP 503). */
public class ServiceIndisponibleException extends RuntimeException {
    public ServiceIndisponibleException(String message) {
        super(message);
    }
}
