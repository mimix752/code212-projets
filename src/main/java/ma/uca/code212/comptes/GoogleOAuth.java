package ma.uca.code212.comptes;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import ma.uca.code212.web.Json;

/**
 * Connexion avec Google (OAuth 2.0, code d'autorisation côté serveur).
 * L'identifiant et le secret du client viennent de la configuration (GOOGLE_CLIENT_ID,
 * GOOGLE_CLIENT_SECRET) et ne sont jamais envoyés au navigateur.
 */
public final class GoogleOAuth {
    public static final String AUTORISATION = "https://accounts.google.com/o/oauth2/v2/auth";
    public static final String JETON = "https://oauth2.googleapis.com/token";
    public static final String PROFIL = "https://openidconnect.googleapis.com/v1/userinfo";

    private final String clientId;
    private final String secret;
    private final String retour;
    private final String urlAutorisation;
    private final String urlJeton;
    private final String urlProfil;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GoogleOAuth(String clientId, String secret, String retour, String urlAutorisation, String urlJeton, String urlProfil) {
        this.clientId = clientId;
        this.secret = secret;
        this.retour = retour;
        this.urlAutorisation = urlAutorisation;
        this.urlJeton = urlJeton;
        this.urlProfil = urlProfil;
    }

    public GoogleOAuth(String clientId, String secret, String retour) {
        this(clientId, secret, retour, AUTORISATION, JETON, PROFIL);
    }

    /** Adresse vers laquelle le navigateur est envoyé ; {@code etat} protège contre la falsification. */
    public String adresseAutorisation(String etat) {
        var p = new LinkedHashMap<String, String>();
        p.put("client_id", clientId);
        p.put("redirect_uri", retour);
        p.put("response_type", "code");
        p.put("scope", "openid email profile");
        p.put("state", etat);
        p.put("prompt", "select_account");
        return urlAutorisation + "?" + encoder(p);
    }

    /** Échange le code reçu contre un jeton, puis lit l'adresse et le nom du compte Google. */
    public ProfilGoogle profil(String code) throws IOException, InterruptedException {
        var p = new LinkedHashMap<String, String>();
        p.put("code", code);
        p.put("client_id", clientId);
        p.put("client_secret", secret);
        p.put("redirect_uri", retour);
        p.put("grant_type", "authorization_code");
        var demande = HttpRequest.newBuilder(URI.create(urlJeton)).timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(encoder(p))).build();
        var reponse = http.send(demande, HttpResponse.BodyHandlers.ofString());
        if (reponse.statusCode() != 200) {
            throw new IOException("Google a refusé le code (HTTP " + reponse.statusCode() + ")");
        }
        String acces = Json.MAPPER.readTree(reponse.body()).path("access_token").asText("");
        if (acces.isEmpty()) {
            throw new IOException("Réponse de Google sans jeton d'accès");
        }
        var lecture = HttpRequest.newBuilder(URI.create(urlProfil)).timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer " + acces).GET().build();
        var profil = http.send(lecture, HttpResponse.BodyHandlers.ofString());
        if (profil.statusCode() != 200) {
            throw new IOException("Profil Google illisible (HTTP " + profil.statusCode() + ")");
        }
        JsonNode j = Json.MAPPER.readTree(profil.body());
        return new ProfilGoogle(j.path("email").asText(null), j.path("name").asText(null),
            j.path("email_verified").asBoolean(false));
    }

    private static String encoder(Map<String, String> p) {
        return p.entrySet().stream()
            .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
    }
}
