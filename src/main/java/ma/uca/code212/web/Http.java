package ma.uca.code212.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.logging.Level;
import java.util.logging.Logger;
import ma.uca.code212.StockageException;
import ma.uca.code212.comptes.EmailDejaUtiliseException;
import ma.uca.code212.comptes.IdentifiantsInvalidesException;
import ma.uca.code212.comptes.TropDeTentativesException;
import ma.uca.code212.soumissions.RevisionDejaSoumiseException;
import ma.uca.code212.soumissions.TransitionRefuseeException;
import ma.uca.code212.soumissions.VersionDejaSoumiseException;

/** Lecture des requêtes JSON et écriture des réponses, communes à /api et /auth. */
final class Http {
    private static final Logger JOURNAL = Logger.getLogger(Http.class.getName());
    private static final int CORPS_MAX = 64 * 1024;

    private Http() {}

    static void exigerMethode(HttpExchange ex, String methode) {
        if (!ex.getRequestMethod().equals(methode)) {
            throw new MethodeInterditeException(methode);
        }
    }

    /**
     * Corps JSON d'une écriture. Le Content-Type JSON est exigé : un formulaire d'un autre site ne
     * peut pas en envoyer sans pré-vérification CORS, ce qui protège les sessions (CSRF).
     */
    static JsonNode corpsJson(HttpExchange ex) throws IOException {
        String type = ex.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase().startsWith("application/json")) {
            throw new IllegalArgumentException("Corps JSON attendu (Content-Type: application/json)");
        }
        byte[] octets = ex.getRequestBody().readNBytes(CORPS_MAX + 1);
        if (octets.length > CORPS_MAX) {
            throw new IllegalArgumentException("Corps trop volumineux");
        }
        JsonNode corps;
        try {
            corps = Json.MAPPER.readTree(octets.length == 0 ? "{}".getBytes(StandardCharsets.UTF_8) : octets);
        } catch (IOException e) {
            throw new IllegalArgumentException("JSON invalide");
        }
        if (corps == null || !corps.isObject()) {
            throw new IllegalArgumentException("Objet JSON attendu");
        }
        return corps;
    }

    static String texte(JsonNode b, String champ) {
        JsonNode v = b.get(champ);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isTextual()) {
            throw new IllegalArgumentException("Le champ " + champ + " doit être un texte");
        }
        return v.asText();
    }

    static int entierPositif(JsonNode b, String champ) {
        JsonNode v = b.get(champ);
        if (v == null || !v.canConvertToInt() || !v.isIntegralNumber() || v.asInt() <= 0) {
            throw new IllegalArgumentException("Le champ " + champ + " doit être un entier positif");
        }
        return v.asInt();
    }

    static boolean booleen(JsonNode b, String champ) {
        JsonNode v = b.get(champ);
        if (v == null || !v.isBoolean()) {
            throw new IllegalArgumentException("Le champ " + champ + " doit valoir true ou false");
        }
        return v.asBoolean();
    }

    /** Traduit une erreur en réponse JSON {"erreur": …} ; une erreur imprévue ne révèle rien de l'interne. */
    static void repondreErreur(HttpExchange ex, RuntimeException e) throws IOException {
        int statut = statut(e);
        String message = e.getMessage();
        if (statut == 405) {
            ex.getResponseHeaders().set("Allow", ((MethodeInterditeException) e).attendue());
            message = "Méthode non autorisée";
        } else if (statut == 500) {
            JOURNAL.log(Level.SEVERE, "Erreur sur " + ex.getRequestMethod() + " " + ex.getRequestURI().getPath(), e);
            message = e instanceof StockageException ? "Stockage indisponible, réessayez dans un instant" : "Erreur interne";
        }
        json(ex, statut, Map.of("erreur", message == null ? "Erreur" : message));
    }

    private static int statut(RuntimeException e) {
        if (e instanceof NonConnecteException || e instanceof IdentifiantsInvalidesException) {
            return 401;
        }
        if (e instanceof AccesRefuseException) {
            return 403;
        }
        if (e instanceof NoSuchElementException) {
            return 404;
        }
        if (e instanceof MethodeInterditeException) {
            return 405;
        }
        if (e instanceof TransitionRefuseeException || e instanceof RevisionDejaSoumiseException
            || e instanceof VersionDejaSoumiseException || e instanceof EmailDejaUtiliseException) {
            return 409;
        }
        if (e instanceof TropDeTentativesException) {
            return 429;
        }
        if (e instanceof IllegalArgumentException) {
            return 400;
        }
        if (e instanceof ServiceIndisponibleException) {
            return 503;
        }
        return 500;
    }

    static void json(HttpExchange ex, int statut, Object valeur) throws IOException {
        envoyer(ex, statut, "application/json; charset=UTF-8", Json.MAPPER.writeValueAsBytes(valeur));
    }

    static void envoyer(HttpExchange ex, int statut, String type, byte[] octets) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.sendResponseHeaders(statut, octets.length);
        ex.getResponseBody().write(octets);
    }

    static void rediriger(HttpExchange ex, String adresse) throws IOException {
        ex.getResponseHeaders().set("Location", adresse);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(302, -1);
    }

    /** Méthode HTTP refusée sur une route existante. */
    static final class MethodeInterditeException extends RuntimeException {
        private final String attendue;

        MethodeInterditeException(String attendue) {
            super("Méthode non autorisée");
            this.attendue = attendue;
        }

        String attendue() {
            return attendue;
        }
    }
}
