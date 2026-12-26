package ma.uca.code212;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import ma.uca.code212.soumissions.DepotEnMemoire;
import ma.uca.code212.soumissions.DepotJdbc;
import ma.uca.code212.soumissions.DepotSoumissions;
import ma.uca.code212.soumissions.ServiceSoumissions;
import ma.uca.code212.web.ApiSoumissions;
import ma.uca.code212.web.Json;
import ma.uca.code212.web.PagesStatiques;

/**
 * Service Code 212. Variables d'environnement :
 * APP_HOST (127.0.0.1), PORT (8080), DB_URL / DB_USER / DB_PASSWORD (sinon mémoire),
 * DELAI_MS (0 : variante dégradée du chantier 05), GIT_COMMIT, BUILD_NUMBER (injectés dans l'image).
 */
public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Integer.parseInt(env("PORT", "8080"));
        String hote = env("APP_HOST", "127.0.0.1");
        long delaiMs = Long.parseLong(env("DELAI_MS", "0"));

        var reservations = new ServiceReservations();
        var debut = LocalDateTime.of(2026, 12, 15, 9, 0);
        reservations.reserver("CAM-01", "Equipe demo", debut, debut.plusHours(1));

        DepotSoumissions depot;
        String url = System.getenv("DB_URL");
        if (url != null && !url.isBlank()) {
            depot = new DepotJdbc(url, env("DB_USER", "code212"), env("DB_PASSWORD", "")).migrer();
            System.out.println("Persistance : PostgreSQL (" + url + ")");
        } else {
            depot = new DepotEnMemoire();
            System.out.println("Persistance : mémoire (définir DB_URL pour PostgreSQL)");
        }
        var soumissions = new ServiceSoumissions(depot);

        var serveur = HttpServer.create(new InetSocketAddress(hote, port), 0);
        serveur.setExecutor(Executors.newFixedThreadPool(16));
        serveur.createContext("/health", exchange -> repondre(exchange, "/health", "ok\n"));
        serveur.createContext("/version", exchange -> {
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
        serveur.createContext("/api/", ralenti(delaiMs, new ApiSoumissions(soumissions)));
        serveur.createContext("/", new PagesStatiques());
        serveur.start();
        System.out.println("Code 212 : http://" + hote + ":" + serveur.getAddress().getPort()
            + (delaiMs > 0 ? " (variante dégradée : +" + delaiMs + " ms)" : ""));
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
