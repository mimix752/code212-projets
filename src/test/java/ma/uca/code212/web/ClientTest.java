package ma.uca.code212.web;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;

/** Petit client HTTP de test qui garde ses cookies et ne suit pas les redirections. */
final class ClientTest {
    private final String base;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    final Map<String, String> cookies = new LinkedHashMap<>();
    String cle;

    ClientTest(String base) {
        this.base = base;
    }

    HttpResponse<String> get(String chemin) throws IOException, InterruptedException {
        return envoyer(requete(chemin).GET());
    }

    HttpResponse<String> post(String chemin, String json) throws IOException, InterruptedException {
        return envoyer(requete(chemin).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    HttpResponse<String> postTexte(String chemin, String corps) throws IOException, InterruptedException {
        return envoyer(requete(chemin).header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString(corps)));
    }

    HttpResponse<String> envoyer(String methode, String chemin) throws IOException, InterruptedException {
        return envoyer(requete(chemin).method(methode, HttpRequest.BodyPublishers.noBody()));
    }

    private HttpRequest.Builder requete(String chemin) {
        var b = HttpRequest.newBuilder(URI.create(chemin.startsWith("http") ? chemin : base + chemin));
        if (!cookies.isEmpty()) {
            b.header("Cookie", String.join("; ", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList()));
        }
        if (cle != null) {
            b.header(Acces.EN_TETE_CLE, cle);
        }
        return b;
    }

    private HttpResponse<String> envoyer(HttpRequest.Builder b) throws IOException, InterruptedException {
        var r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        for (String c : r.headers().allValues("Set-Cookie")) {
            String paire = c.split(";", 2)[0];
            int egal = paire.indexOf('=');
            String nom = paire.substring(0, egal), valeur = paire.substring(egal + 1);
            if (valeur.isEmpty() || c.contains("Max-Age=0")) {
                cookies.remove(nom);
            } else {
                cookies.put(nom, valeur);
            }
        }
        return r;
    }
}
