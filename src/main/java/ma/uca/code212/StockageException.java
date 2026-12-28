package ma.uca.code212;

/** La base de données n'a pas répondu ou a refusé une requête inattendue. L'API répond HTTP 500. */
public class StockageException extends RuntimeException {
    public StockageException(Throwable cause) {
        super("Stockage indisponible", cause);
    }
}
