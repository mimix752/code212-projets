package ma.uca.code212.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import ma.uca.code212.comptes.Role;

/**
 * Sert le site (src/main/resources/web). La présentation et la connexion sont publiques ; les pages
 * de l'application demandent une session, et l'espace encadrant le rôle ENCADRANT. Le contrôle est
 * fait ici, côté serveur, avant d'envoyer la page.
 */
public final class PagesStatiques implements HttpHandler {
    private static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=UTF-8", "css", "text/css; charset=UTF-8",
        "js", "application/javascript; charset=UTF-8", "svg", "image/svg+xml", "png", "image/png",
        "ico", "image/x-icon", "json", "application/json; charset=UTF-8");
    private static final Set<String> APPLICATION = Set.of(
        "/accueil.html", "/versions.html", "/version.html", "/mesures.html", "/encadrant.html");
    /** Un fichier du site : dossiers et nom en minuscules, une extension. Exclut « .. » et les dossiers. */
    private static final Pattern FICHIER = Pattern.compile("(/[a-z0-9_-]+)+\\.[a-z0-9]+");

    private final Acces acces;

    public PagesStatiques(Acces acces) {
        this.acces = acces;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try (ex) {
            try {
                servir(ex);
            } catch (RuntimeException e) {
                Http.repondreErreur(ex, e);
            }
        }
    }

    private void servir(HttpExchange ex) throws IOException {
        String chemin = ex.getRequestURI().getPath();
        if (chemin.equals("/")) {
            chemin = "/index.html";
        }
        if (!FICHIER.matcher(chemin).matches() || !ex.getRequestMethod().equals("GET")) {
            introuvable(ex);
            return;
        }
        var u = acces.utilisateur(ex);
        if (APPLICATION.contains(chemin) && u.isEmpty()) {
            String requete = ex.getRequestURI().getRawQuery();
            String suite = chemin + (requete == null ? "" : "?" + requete);
            Http.rediriger(ex, "/connexion.html?suite=" + URLEncoder.encode(suite, StandardCharsets.UTF_8));
            return;
        }
        if (chemin.equals("/encadrant.html") && u.map(compte -> compte.role() != Role.ENCADRANT).orElse(true)) {
            Http.rediriger(ex, "/accueil.html?refuse=encadrant");
            return;
        }
        if (chemin.equals("/connexion.html") && u.isPresent()) {
            Http.rediriger(ex, "/accueil.html");
            return;
        }
        try (var in = PagesStatiques.class.getResourceAsStream("/web" + chemin)) {
            if (in == null) {
                introuvable(ex);
                return;
            }
            String ext = chemin.substring(chemin.lastIndexOf('.') + 1);
            ex.getResponseHeaders().set("X-Frame-Options", "DENY");
            ex.getResponseHeaders().set("Referrer-Policy", "same-origin");
            Http.envoyer(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), in.readAllBytes());
        }
    }

    private static void introuvable(HttpExchange ex) throws IOException {
        Http.envoyer(ex, 404, "text/plain; charset=UTF-8", "Route inconnue\n".getBytes(StandardCharsets.UTF_8));
    }
}
