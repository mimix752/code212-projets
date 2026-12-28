package ma.uca.code212;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import ma.uca.code212.comptes.DepotUtilisateurs;
import ma.uca.code212.comptes.DepotUtilisateursEnMemoire;
import ma.uca.code212.comptes.DepotUtilisateursJdbc;
import ma.uca.code212.comptes.Domaines;
import ma.uca.code212.comptes.GoogleOAuth;
import ma.uca.code212.comptes.ServiceComptes;
import ma.uca.code212.comptes.Sessions;
import ma.uca.code212.soumissions.DepotEnMemoire;
import ma.uca.code212.soumissions.DepotJdbc;
import ma.uca.code212.soumissions.DepotSoumissions;
import ma.uca.code212.soumissions.ServiceSoumissions;
import ma.uca.code212.web.Acces;
import ma.uca.code212.web.ApiAuth;
import ma.uca.code212.web.ApiSoumissions;
import ma.uca.code212.web.Json;
import ma.uca.code212.web.PagesStatiques;

/**
 * Service Code 212. Variables d'environnement :
 * APP_HOST (127.0.0.1), PORT (8080), DB_URL / DB_USER / DB_PASSWORD (sinon mémoire),
 * DELAI_MS (0 : variante dégradée du chantier 05), GIT_COMMIT, BUILD_NUMBER (injectés dans l'image),
 * CLE_API_JENKINS (clé de Jenkins, en-tête X-Cle-Api), URL_PUBLIQUE (http://localhost:8090),
 * GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET (connexion Google), DOMAINE_EQUIPE (uca.ac.ma),
 * DOMAINE_ENCADRANT (uca.ma), ENCADRANTS (adresses encadrant autorisées à s'inscrire avec un mot de
 * passe, séparées par des virgules). Les secrets restent dans la configuration du labo, jamais dans Git.
 */
public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Integer.parseInt(env("PORT", "8080"));
        String hote = env("APP_HOST", "127.0.0.1");
        long delaiMs = Long.parseLong(env("DELAI_MS", "0"));

        DepotSoumissions depot;
        DepotUtilisateurs utilisateurs;
        String url = System.getenv("DB_URL");
        if (url != null && !url.isBlank()) {
            String u = env("DB_USER", "code212");
            String mdp = env("DB_PASSWORD", "");
            depot = new DepotJdbc(url, u, mdp).migrer();
            utilisateurs = new DepotUtilisateursJdbc(url, u, mdp);
            System.out.println("Persistance : PostgreSQL (" + url + ")");
        } else {
            depot = new DepotEnMemoire();
            utilisateurs = new DepotUtilisateursEnMemoire();
            System.out.println("Persistance : mémoire (définir DB_URL pour PostgreSQL)");
        }
        var encadrants = Arrays.stream(env("ENCADRANTS", "").split("[,;\\s]+"))
            .filter(a -> !a.isBlank()).collect(Collectors.toSet());
        var comptes = new ServiceComptes(utilisateurs,
            new Domaines(env("DOMAINE_EQUIPE", "uca.ac.ma"), env("DOMAINE_ENCADRANT", "uca.ma")), encadrants);
        String urlPublique = env("URL_PUBLIQUE", "http://localhost:8090").replaceAll("/+$", "");
        String cle = System.getenv("CLE_API_JENKINS");
        var acces = new Acces(new Sessions(), comptes, cle, urlPublique.startsWith("https://"));
        GoogleOAuth google = null;
        if (!env("GOOGLE_CLIENT_ID", "").isEmpty() && !env("GOOGLE_CLIENT_SECRET", "").isEmpty()) {
            google = new GoogleOAuth(env("GOOGLE_CLIENT_ID", ""), env("GOOGLE_CLIENT_SECRET", ""),
                urlPublique + "/auth/google/retour");
        }
        System.out.println("Comptes : équipes @" + comptes.domaines().equipe() + ", encadrants @"
            + comptes.domaines().encadrant() + " · Google " + (google == null ? "non configuré" : "configuré")
            + " · encadrants déclarés : " + encadrants.size()
            + " · clé Jenkins " + (acces.cleConfiguree() ? "configurée" : "ABSENTE : les résultats de Jenkins sont refusés"));

        var serveur = creerServeur(hote, port, delaiMs, new ServiceSoumissions(depot), acces, google);
        serveur.start();
        System.out.println("Code 212 : http://" + hote + ":" + serveur.getAddress().getPort()
            + (delaiMs > 0 ? " (variante dégradée : +" + delaiMs + " ms)" : ""));
    }

    /** Assemble les routes ; utilisé par main et par les tests d'intégration du serveur. */
    public static HttpServer creerServeur(String hote, int port, long delaiMs, ServiceSoumissions soumissions,
                                          Acces acces, GoogleOAuth google) throws IOException {
        var reservations = new ServiceReservations();
        var debut = LocalDateTime.of(2026, 12, 15, 9, 0);
        reservations.reserver("CAM-01", "Equipe demo", debut, debut.plusHours(1));

        var serveur = HttpServer.create(new InetSocketAddress(hote, port), 0);
        serveur.setExecutor(Executors.newFixedThreadPool(16));
        serveur.createContext("/health", exchange -> repondre(exchange, "/health", "ok\n"));
        var pages = new PagesStatiques(acces);
        serveur.createContext("/version", exchange -> {
            // Le contexte /version reçoit aussi /versions.html et /version.html (préfixe) : ce sont des pages
            if (!exchange.getRequestURI().getPath().equals("/version")) {
                pages.handle(exchange);
                return;
            }
            var infos = new LinkedHashMap<String, Object>();
            infos.put("commit", env("GIT_COMMIT", "inconnu"));
            infos.put("build", env("BUILD_NUMBER", "inconnu"));
            infos.put("delaiMs", delaiMs);
            repondreJson(exchange, Json.MAPPER.writeValueAsString(infos));
        });
        serveur.createContext("/materiels", ralenti(delaiMs, exchange -> {
            var catalogue = reservations.catalogue().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .map(entree -> entree.getKey() + " " + entree.getValue())
                .collect(Collectors.joining("\n", "", "\n"));
            repondre(exchange, "/materiels", catalogue);
        }));
        serveur.createContext("/reservations", ralenti(delaiMs, exchange -> {
            var liste = reservations.lister().stream()
                .map(Reservation::toString)
                .collect(Collectors.joining("\n", "", "\n"));
            repondre(exchange, "/reservations", liste);
        }));
        serveur.createContext("/api/", ralenti(delaiMs, new ApiSoumissions(soumissions, acces)));
        serveur.createContext("/auth/", new ApiAuth(acces, google));
        serveur.createContext("/", pages);
        return serveur;
    }

    /** Chantier 05 : la variante de démonstration ralentit les réponses de l'API. */
    private static HttpHandler ralenti(long delaiMs, HttpHandler handler) {
        if (delaiMs <= 0) {
            return handler;
        }
        return exchange -> {
            try {
                Thread.sleep(delaiMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            handler.handle(exchange);
        };
    }

    private static String env(String nom, String defaut) {
        String v = System.getenv(nom);
        return v == null || v.isBlank() ? defaut : v;
    }

    private static void repondreJson(HttpExchange exchange, String json) throws IOException {
        try (exchange) {
            byte[] donnees = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(200, donnees.length);
            exchange.getResponseBody().write(donnees);
        }
    }

    private static void repondre(HttpExchange exchange, String route, String contenu)
        throws IOException {
        try (exchange) {
            int statut = 200;
            if (!route.equals(exchange.getRequestURI().getPath())) {
                statut = 404;
                contenu = "Route inconnue\n";
            } else if (!"GET".equals(exchange.getRequestMethod())) {
                statut = 405;
                exchange.getResponseHeaders().set("Allow", "GET");
                contenu = "Méthode non autorisée\n";
            }
            byte[] donnees = contenu.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(statut, donnees.length);
            exchange.getResponseBody().write(donnees);
        }
    }
}
