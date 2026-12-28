package ma.uca.code212.web;

import com.sun.net.httpserver.HttpExchange;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;
import ma.uca.code212.comptes.Role;
import ma.uca.code212.comptes.ServiceComptes;
import ma.uca.code212.comptes.Sessions;
import ma.uca.code212.comptes.Utilisateur;

/**
 * Qui fait la requête, et a-t-il le droit de faire cette action ? Trois acteurs, chacun avec sa preuve :
 * <ul>
 *   <li>une équipe : session d'un compte @uca.ac.ma (dépôt d'une version) ;</li>
 *   <li>l'encadrant, aussi validateur : session d'un compte @uca.ma (autorisation, Product Label) ;</li>
 *   <li>Jenkins : en-tête X-Cle-Api égal à CLE_API_JENKINS (build, image attestée, recette).</li>
 * </ul>
 * Aucune preuve n'en remplace une autre : la clé de Jenkins ne dépose ni n'autorise rien, et une
 * session ne publie jamais un résultat de Jenkins. Le contrôle est fait ici, côté serveur.
 */
public final class Acces {
    public static final String COOKIE = "c212_session";
    public static final String EN_TETE_CLE = "X-Cle-Api";

    private final Sessions sessions;
    private final ServiceComptes comptes;
    private final byte[] cleJenkins;
    private final boolean cookieSecurise;

    /**
     * @param cleJenkins clé d'API de Jenkins (CLE_API_JENKINS) ; nulle ou vide : les routes de Jenkins
     *                   répondent 503 tant que la clé n'est pas configurée
     */
    public Acces(Sessions sessions, ServiceComptes comptes, String cleJenkins, boolean cookieSecurise) {
        this.sessions = sessions;
        this.comptes = comptes;
        this.cleJenkins = cleJenkins == null || cleJenkins.isBlank()
            ? null : cleJenkins.trim().getBytes(StandardCharsets.UTF_8);
        this.cookieSecurise = cookieSecurise;
    }

    public Sessions sessions() {
        return sessions;
    }

    public ServiceComptes comptes() {
        return comptes;
    }

    public Optional<Utilisateur> utilisateur(HttpExchange ex) {
        return cookie(ex, COOKIE).flatMap(sessions::utilisateur).flatMap(comptes::trouver);
    }

    public boolean cleConfiguree() {
        return cleJenkins != null;
    }

    /** Dépôt d'une version : une équipe connectée. */
    public Utilisateur exigerEquipe(HttpExchange ex) {
        return exigerRole(ex, Role.EQUIPE, "Seule une équipe dépose une version.");
    }

    /** Autorisation d'une image et Product Label : l'encadrant connecté (qui est aussi le validateur). */
    public Utilisateur exigerEncadrant(HttpExchange ex) {
        return exigerRole(ex, Role.ENCADRANT, "Réservé à l'encadrant.");
    }

    /** Résultats de build, image attestée et recette : Jenkins, avec sa clé. */
    public void exigerJenkins(HttpExchange ex) {
        if (cleJenkins == null) {
            throw new ServiceIndisponibleException("La clé de Jenkins (CLE_API_JENKINS) n'est pas configurée sur la "
                + "plateforme : aucun résultat de Jenkins n'est accepté.");
        }
        String cle = ex.getRequestHeaders().getFirst(EN_TETE_CLE);
        if (cle != null && MessageDigest.isEqual(cleJenkins, cle.trim().getBytes(StandardCharsets.UTF_8))) {
            return;
        }
        if (cle == null && utilisateur(ex).isPresent()) {
            throw new AccesRefuseException("Réservé à Jenkins.");
        }
        throw new NonConnecteException("Clé d'API de Jenkins absente ou invalide (en-tête " + EN_TETE_CLE + ").");
    }

    private Utilisateur exigerRole(HttpExchange ex, Role role, String message) {
        var u = utilisateur(ex).orElseThrow(() -> new NonConnecteException("Connexion requise."));
        if (u.role() != role) {
            throw new AccesRefuseException(message);
        }
        return u;
    }

    public String cookieSession(String jeton) {
        return COOKIE + "=" + jeton + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + Sessions.DUREE.toSeconds()
            + (cookieSecurise ? "; Secure" : "");
    }

    public String cookieEfface(String nom, String chemin) {
        return nom + "=; Path=" + chemin + "; HttpOnly; SameSite=Lax; Max-Age=0" + (cookieSecurise ? "; Secure" : "");
    }

    public boolean cookieSecurise() {
        return cookieSecurise;
    }

    public static Optional<String> cookie(HttpExchange ex, String nom) {
        for (String ligne : ex.getRequestHeaders().getOrDefault("Cookie", List.of())) {
            for (String morceau : ligne.split(";")) {
                String m = morceau.trim();
                int egal = m.indexOf('=');
                if (egal > 0 && m.substring(0, egal).equals(nom)) {
                    return Optional.of(m.substring(egal + 1));
                }
            }
        }
        return Optional.empty();
    }
}
