package ma.uca.code212.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import ma.uca.code212.Application;
import ma.uca.code212.comptes.DepotUtilisateursEnMemoire;
import ma.uca.code212.comptes.Domaines;
import ma.uca.code212.comptes.GoogleOAuth;
import ma.uca.code212.comptes.ServiceComptes;
import ma.uca.code212.comptes.Sessions;
import ma.uca.code212.soumissions.DepotEnMemoire;
import ma.uca.code212.soumissions.ServiceSoumissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Le parcours « Se connecter avec Google » contre un faux serveur Google local. */
class ConnexionGoogleTest {
    private HttpServer faux;
    private HttpServer serveur;
    private String base;
    private final AtomicReference<String> email = new AtomicReference<>("prof@uca.ma");
    private final AtomicReference<String> codeRecu = new AtomicReference<>();

    @BeforeEach
    void demarrer() throws Exception {
        faux = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        faux.createContext("/token", ex -> {
            String corps = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            codeRecu.set(corps);
            boolean ok = corps.contains("code=bon-code") && corps.contains("client_secret=secret-test");
            byte[] r = (ok ? "{\"access_token\":\"jeton-acces\"}" : "{\"error\":\"invalid_grant\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 400, r.length);
            ex.getResponseBody().write(r);
            ex.close();
        });
        faux.createContext("/userinfo", ex -> {
            boolean ok = "Bearer jeton-acces".equals(ex.getRequestHeaders().getFirst("Authorization"));
            byte[] r = ("{\"email\":\"" + email.get() + "\",\"name\":\"Pr. Prof\",\"email_verified\":true}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 401, r.length);
            ex.getResponseBody().write(r);
            ex.close();
        });
        faux.start();
        String g = "http://127.0.0.1:" + faux.getAddress().getPort();
        var comptes = new ServiceComptes(new DepotUtilisateursEnMemoire(), Domaines.parDefaut(), java.util.Set.of());
        var acces = new Acces(new Sessions(), comptes, null, false);
        var google = new GoogleOAuth("client-test", "secret-test", "http://localhost/auth/google/retour",
            g + "/auth", g + "/token", g + "/userinfo");
        serveur = Application.creerServeur("127.0.0.1", 0, 0, new ServiceSoumissions(new DepotEnMemoire()), acces, google);
        serveur.start();
        base = "http://127.0.0.1:" + serveur.getAddress().getPort();
    }

    @AfterEach
    void arreter() {
        serveur.stop(0);
        faux.stop(0);
    }

    private String etat(ClientTest c) throws Exception {
        var r = c.get("/auth/google");
        assertEquals(302, r.statusCode());
        String location = r.headers().firstValue("Location").orElseThrow();
        assertTrue(location.contains("client_id=client-test"));
        assertTrue(location.contains("redirect_uri=" + java.net.URLEncoder.encode("http://localhost/auth/google/retour", StandardCharsets.UTF_8)));
        String q = URI.create(location).getRawQuery();
        for (String p : q.split("&")) {
            if (p.startsWith("state=")) {
                return URLDecoder.decode(p.substring(6), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("pas de state");
    }

    @Test
    @DisplayName("Google : compte encadrant créé, session ouverte, retour vers l'accueil")
    void connexionReussie() throws Exception {
        var c = new ClientTest(base);
        String etat = etat(c);
        var r = c.get("/auth/google/retour?code=bon-code&state=" + etat);
        assertEquals(302, r.statusCode());
        assertEquals("/accueil.html", r.headers().firstValue("Location").orElse(""));
        assertTrue(codeRecu.get().contains("grant_type=authorization_code"));
        var moi = c.get("/auth/moi");
        assertEquals(200, moi.statusCode());
        assertTrue(moi.body().contains("\"role\":\"ENCADRANT\""));
        assertTrue(new ClientTest(base).get("/auth/config").body().contains("\"google\":true"));
    }

    @Test
    @DisplayName("Google : état falsifié, code refusé ou adresse hors UCA renvoient vers la connexion")
    void refus() throws Exception {
        var c = new ClientTest(base);
        etat(c);
        assertEquals("/connexion.html?erreur=google-etat",
            c.get("/auth/google/retour?code=bon-code&state=falsifie").headers().firstValue("Location").orElse(""));
        String etat = etat(c);
        assertEquals("/connexion.html?erreur=google-echec",
            c.get("/auth/google/retour?code=mauvais&state=" + etat).headers().firstValue("Location").orElse(""));
        email.set("quelquun@gmail.com");
        etat = etat(c);
        assertEquals("/connexion.html?erreur=domaine",
            c.get("/auth/google/retour?code=bon-code&state=" + etat).headers().firstValue("Location").orElse(""));
        assertEquals("/connexion.html?erreur=google-annule",
            c.get("/auth/google/retour?error=access_denied").headers().firstValue("Location").orElse(""));
        assertEquals(401, c.get("/auth/moi").statusCode());
    }
}
