package ma.uca.code212.contrat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import ma.uca.code212.soumissions.ResultatBuild;
import ma.uca.code212.web.Json;

/**
 * Chantier 02 : adaptateur consommateur. La plateforme lit le résultat d'un build par un GET
 * dont la réponse contient commit, buildNumber et passed.
 */
public final class ClientResultatBuild {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String urlBase;

    public ClientResultatBuild(String urlBase) {
        this.urlBase = urlBase.endsWith("/") ? urlBase.substring(0, urlBase.length() - 1) : urlBase;
    }

    public ResultatBuild lire(int buildNumber) throws IOException, InterruptedException {
        var requete = HttpRequest.newBuilder(URI.create(urlBase + "/builds/" + buildNumber))
            .header("Accept", "application/json").GET().build();
        var reponse = http.send(requete, HttpResponse.BodyHandlers.ofString());
        if (reponse.statusCode() != 200) {
            throw new IOException("Résultat du build " + buildNumber + " indisponible : HTTP " + reponse.statusCode());
        }
        var resultat = Json.MAPPER.readValue(reponse.body(), ResultatBuild.class);
        if (resultat.commit() == null) {
            throw new IOException("Réponse sans champ commit : impossible de lier le build à une révision");
        }
        return resultat;
    }
}
