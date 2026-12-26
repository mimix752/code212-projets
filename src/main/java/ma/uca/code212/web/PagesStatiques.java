package ma.uca.code212.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Sert l'interface web (src/main/resources/web) à la racine du service. */
public final class PagesStatiques implements HttpHandler {
    private static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=UTF-8", "css", "text/css; charset=UTF-8",
        "js", "application/javascript; charset=UTF-8", "svg", "image/svg+xml");

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String chemin = ex.getRequestURI().getPath();
            if (chemin.equals("/")) {
                chemin = "/index.html";
            }
            if (chemin.contains("..") || !ex.getRequestMethod().equals("GET")) {
                ApiSoumissions.envoyer(ex, 404, "text/plain; charset=UTF-8", "Route inconnue\n".getBytes(StandardCharsets.UTF_8));
                return;
            }
            try (var in = PagesStatiques.class.getResourceAsStream("/web" + chemin)) {
                if (in == null) {
                    ApiSoumissions.envoyer(ex, 404, "text/plain; charset=UTF-8", "Route inconnue\n".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                String ext = chemin.substring(chemin.lastIndexOf('.') + 1);
                ApiSoumissions.envoyer(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), in.readAllBytes());
            }
        }
    }
}
