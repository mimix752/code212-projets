package ma.uca.code212.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import ma.uca.code212.comptes.GoogleOAuth;
import ma.uca.code212.comptes.Utilisateur;

/**
 * Comptes :
 * <pre>
 * POST /auth/inscription   {nom, email, motDePasse}   crée le compte et ouvre la session
 * POST /auth/connexion     {email, motDePasse}
 * POST /auth/deconnexion
 * GET  /auth/moi           l'utilisateur connecté, 401 sinon
 * GET  /auth/config        Google disponible ? domaines acceptés ? inscription encadrant ouverte ?
 * GET  /auth/google        vers Google ; retour sur /auth/google/retour
 * </pre>
 */
public final class ApiAuth implements HttpHandler {
    static final String COOKIE_ETAT = "c212_oauth";
    private static final SecureRandom HASARD = new SecureRandom();

    private final Acces acces;
    private final GoogleOAuth google;

    /** @param google nul quand GOOGLE_CLIENT_ID et GOOGLE_CLIENT_SECRET ne sont pas configurés */
    public ApiAuth(Acces acces, GoogleOAuth google) {
        this.acces = acces;
        this.google = google;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try (ex) {
            try {
                switch (ex.getRequestURI().getPath().replaceAll("/+$", "")) {
                    case "/auth/inscription" -> {
                        Http.exigerMethode(ex, "POST");
                        JsonNode b = Http.corpsJson(ex);
                        var u = acces.comptes().inscrire(Http.texte(b, "nom"), Http.texte(b, "email"),
                            Http.texte(b, "motDePasse"));
                        ouvrirSession(ex, u, 201);
                    }
                    case "/auth/connexion" -> {
                        Http.exigerMethode(ex, "POST");
                        JsonNode b = Http.corpsJson(ex);
                        var u = acces.comptes().connecter(Http.texte(b, "email"), Http.texte(b, "motDePasse"));
                        ouvrirSession(ex, u, 200);
                    }
                    case "/auth/deconnexion" -> {
                        Http.exigerMethode(ex, "POST");
                        Acces.cookie(ex, Acces.COOKIE).ifPresent(acces.sessions()::fermer);
                        ex.getResponseHeaders().add("Set-Cookie", acces.cookieEfface(Acces.COOKIE, "/"));
                        Http.json(ex, 200, Map.of("ok", true));
                    }
                    case "/auth/moi" -> {
                        Http.exigerMethode(ex, "GET");
                        var u = acces.utilisateur(ex).orElseThrow(() -> new NonConnecteException("Connexion requise."));
                        Http.json(ex, 200, vue(u));
                    }
                    case "/auth/config" -> {
                        Http.exigerMethode(ex, "GET");
                        var m = new LinkedHashMap<String, Object>();
                        m.put("google", google != null);
                        m.put("domaineEquipe", acces.comptes().domaines().equipe());
                        m.put("domaineEncadrant", acces.comptes().domaines().encadrant());
                        m.put("inscriptionEncadrant", acces.comptes().inscriptionEncadrantOuverte());
                        Http.json(ex, 200, m);
                    }
                    case "/auth/google" -> versGoogle(ex);
                    case "/auth/google/retour" -> retourGoogle(ex);
                    default -> throw new NoSuchElementException("Route inconnue");
                }
            } catch (RuntimeException e) {
                Http.repondreErreur(ex, e);
            }
        }
    }

    private void versGoogle(HttpExchange ex) throws IOException {
        Http.exigerMethode(ex, "GET");
        if (google == null) {
            Http.rediriger(ex, "/connexion.html?erreur=google-non-configure");
            return;
        }
        byte[] octets = new byte[24];
        HASARD.nextBytes(octets);
        String etat = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        ex.getResponseHeaders().add("Set-Cookie", COOKIE_ETAT + "=" + etat
            + "; Path=/auth/google; HttpOnly; SameSite=Lax; Max-Age=600" + (acces.cookieSecurise() ? "; Secure" : ""));
        Http.rediriger(ex, google.adresseAutorisation(etat));
    }

    private void retourGoogle(HttpExchange ex) throws IOException {
        Http.exigerMethode(ex, "GET");
        var q = parametres(ex.getRequestURI().getRawQuery());
        ex.getResponseHeaders().add("Set-Cookie", acces.cookieEfface(COOKIE_ETAT, "/auth/google"));
        if (google == null) {
            Http.rediriger(ex, "/connexion.html?erreur=google-non-configure");
            return;
        }
        if (q.containsKey("error")) {
            Http.rediriger(ex, "/connexion.html?erreur=google-annule");
            return;
        }
        String attendu = Acces.cookie(ex, COOKIE_ETAT).orElse(null);
        String etat = q.get("state");
        if (attendu == null || etat == null || !q.containsKey("code") || !MessageDigest.isEqual(
                attendu.getBytes(StandardCharsets.UTF_8), etat.getBytes(StandardCharsets.UTF_8))) {
            Http.rediriger(ex, "/connexion.html?erreur=google-etat");
            return;
        }
        Utilisateur u;
        try {
            u = acces.comptes().connecterGoogle(google.profil(q.get("code")));
        } catch (IllegalArgumentException e) {
            Http.rediriger(ex, "/connexion.html?erreur=domaine");
            return;
        } catch (IOException e) {
            Http.rediriger(ex, "/connexion.html?erreur=google-echec");
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Http.rediriger(ex, "/connexion.html?erreur=google-echec");
            return;
        }
        ex.getResponseHeaders().add("Set-Cookie", acces.cookieSession(acces.sessions().ouvrir(u)));
        Http.rediriger(ex, "/accueil.html");
    }

    private void ouvrirSession(HttpExchange ex, Utilisateur u, int statut) throws IOException {
        Acces.cookie(ex, Acces.COOKIE).ifPresent(acces.sessions()::fermer);
        ex.getResponseHeaders().add("Set-Cookie", acces.cookieSession(acces.sessions().ouvrir(u)));
        Http.json(ex, statut, vue(u));
    }

    static Map<String, Object> vue(Utilisateur u) {
        var m = new LinkedHashMap<String, Object>();
        m.put("id", u.id());
        m.put("email", u.email());
        m.put("nom", u.nom());
        m.put("role", u.role());
        return m;
    }

    private static Map<String, String> parametres(String brut) {
        var m = new HashMap<String, String>();
        if (brut == null) {
            return m;
        }
        for (String paire : brut.split("&")) {
            int egal = paire.indexOf('=');
            if (egal > 0) {
                m.put(URLDecoder.decode(paire.substring(0, egal), StandardCharsets.UTF_8),
                    URLDecoder.decode(paire.substring(egal + 1), StandardCharsets.UTF_8));
            }
        }
        return m;
    }
}
