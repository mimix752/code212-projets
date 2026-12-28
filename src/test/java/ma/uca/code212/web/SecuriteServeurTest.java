package ma.uca.code212.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.util.Set;
import ma.uca.code212.Application;
import ma.uca.code212.comptes.DepotUtilisateursEnMemoire;
import ma.uca.code212.comptes.Domaines;
import ma.uca.code212.comptes.ServiceComptes;
import ma.uca.code212.comptes.Sessions;
import ma.uca.code212.soumissions.DepotEnMemoire;
import ma.uca.code212.soumissions.ServiceSoumissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le serveur complet sur un port libre : chaque écriture vérifie l'acteur côté serveur, même si
 * quelqu'un appelle l'API directement sans passer par l'interface.
 */
class SecuriteServeurTest {
    static final String SHA = "78b85001cc6d9c587a19f953c870794abc830d87";
    static final String DIGEST = "sha256:" + "2d".repeat(32);
    static final String AUTRE_DIGEST = "sha256:" + "3e".repeat(32);
    static final String CLE = "cle-de-test-jenkins";
    static final String PAR_SHA = "/api/projets/code212-projets/revisions/" + SHA;
    static final String BUILD_OK = "{\"commit\":\"" + SHA + "\",\"buildNumber\":10,\"passed\":true}";
    static final String IMAGE = "{\"digest\":\"" + DIGEST + "\",\"buildNumber\":10}";
    static final String AUTORISATION = "{\"digest\":\"" + DIGEST + "\"}";

    private HttpServer serveur;
    private String base;

    @BeforeEach
    void demarrer() throws Exception {
        demarrer(CLE);
    }

    private void demarrer(String cle) throws Exception {
        if (serveur != null) {
            serveur.stop(0);
        }
        var comptes = new ServiceComptes(new DepotUtilisateursEnMemoire(), Domaines.parDefaut(), Set.of("alaoui@uca.ma"));
        var acces = new Acces(new Sessions(), comptes, cle, false);
        serveur = Application.creerServeur("127.0.0.1", 0, 0, new ServiceSoumissions(new DepotEnMemoire()), acces, null);
        serveur.start();
        base = "http://127.0.0.1:" + serveur.getAddress().getPort();
    }

    @AfterEach
    void arreter() {
        serveur.stop(0);
    }

    private ClientTest inscrit(String nom, String email) throws Exception {
        var c = new ClientTest(base);
        var r = c.post("/auth/inscription", "{\"nom\":\"" + nom + "\",\"email\":\"" + email + "\",\"motDePasse\":\"motdepasse-solide\"}");
        assertEquals(201, r.statusCode(), r.body());
        assertTrue(c.cookies.containsKey(Acces.COOKIE));
        return c;
    }

    private ClientTest equipe() throws Exception {
        return inscrit("Equipe C", "equipe.c@uca.ac.ma");
    }

    private ClientTest encadrant() throws Exception {
        return inscrit("Pr. Alaoui", "alaoui@uca.ma");
    }

    private ClientTest jenkins() {
        var c = new ClientTest(base);
        c.cle = CLE;
        return c;
    }

    private static String depot(String version) {
        return "{\"projet\":\"code212-projets\",\"version\":\"" + version + "\",\"revision\":\"" + SHA + "\"}";
    }

    /** V2 déposée, vérifiée et son image attestée : elle attend l'encadrant. */
    private void versionAttestee(ClientTest equipe) throws Exception {
        assertEquals(201, equipe.post("/api/soumissions", depot("V2")).statusCode());
        assertEquals(200, jenkins().post(PAR_SHA + "/build", BUILD_OK).statusCode());
        assertEquals(200, jenkins().post(PAR_SHA + "/image", IMAGE).statusCode());
    }

    @Test
    @DisplayName("Parcours complet : l'équipe dépose, Jenkins publie, l'encadrant autorise et labellise")
    void parcoursAvecLesBonsRoles() throws Exception {
        var equipe = equipe();
        var encadrant = encadrant();
        versionAttestee(equipe);
        var autorisation = encadrant.post("/api/soumissions/1/approbation", AUTORISATION);
        assertEquals(200, autorisation.statusCode(), autorisation.body());
        assertEquals(200, jenkins().get("/api/approbations/" + DIGEST).statusCode());
        assertEquals(200, jenkins().post(PAR_SHA + "/recette",
            "{\"digestObserve\":\"" + DIGEST + "\",\"santeOk\":true}").statusCode());
        var label = encadrant.post("/api/soumissions/1/label", "{\"label\":\"Code 212 Ready\"}");
        assertEquals(200, label.statusCode(), label.body());
        assertTrue(label.body().contains("\"productLabel\":\"Code 212 Ready\""));
        assertTrue(label.body().contains("\"soumisePar\":\"equipe.c@uca.ac.ma\""));
        assertTrue(label.body().contains("\"digestAtteste\":\"" + DIGEST + "\""));

        String journal = equipe.get("/api/evenements").body();
        assertTrue(journal.contains("\"type\":\"APPROBATION\""));
        assertTrue(journal.contains("\"acteur\":\"alaoui@uca.ma\""));
        assertTrue(journal.contains("\"acteur\":\"jenkins\""));
        String csv = equipe.get("/api/evenements.csv").body();
        assertTrue(csv.startsWith("horodatage,projet,version,revision,evenement,build,digest\n"));
        assertTrue(csv.contains(",V2," + SHA + ",LABEL,10," + DIGEST));
    }

    @Test
    @DisplayName("Sans preuve : 401 sur chaque écriture ; les lectures restent ouvertes")
    void anonyme() throws Exception {
        var anonyme = new ClientTest(base);
        assertEquals(401, anonyme.post("/api/soumissions", depot("V2")).statusCode());
        assertEquals(200, anonyme.get("/api/soumissions").statusCode());
        assertEquals(401, anonyme.get("/auth/moi").statusCode());
        equipe().post("/api/soumissions", depot("V2"));
        assertEquals(200, anonyme.get("/api/soumissions/1").statusCode());
        assertEquals(200, anonyme.get(PAR_SHA).statusCode());
        for (String action : new String[] {"approbation", "label", "build", "image", "recette"}) {
            assertEquals(401, anonyme.post("/api/soumissions/1/" + action, "{}").statusCode(), action);
        }
    }

    @Test
    @DisplayName("Mauvais rôle : 403 (l'équipe n'autorise pas, l'encadrant ne dépose pas, une session ne joue pas Jenkins)")
    void mauvaisRole() throws Exception {
        var equipe = equipe();
        var encadrant = encadrant();
        assertEquals(403, encadrant.post("/api/soumissions", depot("V2")).statusCode());
        versionAttestee(equipe);
        var r = equipe.post("/api/soumissions/1/approbation", AUTORISATION);
        assertEquals(403, r.statusCode());
        assertTrue(r.body().contains("encadrant"));
        assertEquals(403, equipe.post("/api/soumissions/1/label", "{\"label\":\"x\"}").statusCode());
        for (var session : new ClientTest[] {equipe, encadrant}) {
            assertEquals(403, session.post(PAR_SHA + "/build", BUILD_OK).statusCode());
            assertEquals(403, session.post(PAR_SHA + "/image", IMAGE).statusCode());
            assertEquals(403, session.post(PAR_SHA + "/recette", "{\"digestObserve\":\"" + DIGEST + "\",\"santeOk\":true}").statusCode());
        }
        assertTrue(equipe.get("/api/soumissions/1").body().contains("\"statut\":\"VERIFIED\""), "rien n'a changé");
    }

    @Test
    @DisplayName("La clé de Jenkins ne remplace aucun rôle : ni dépôt, ni autorisation, ni label")
    void cleJenkinsLimiteeAJenkins() throws Exception {
        versionAttestee(equipe());
        assertEquals(401, jenkins().post("/api/soumissions", depot("V3")).statusCode());
        assertEquals(401, jenkins().post("/api/soumissions/1/approbation", AUTORISATION).statusCode());
        assertEquals(401, jenkins().post(PAR_SHA + "/approbation", AUTORISATION).statusCode());
        assertEquals(401, jenkins().post("/api/soumissions/1/label", "{\"label\":\"x\"}").statusCode());
    }

    @Test
    @DisplayName("Mauvaise clé : 401, avant même de chercher la révision")
    void mauvaiseCle() throws Exception {
        equipe().post("/api/soumissions", depot("V2"));
        var fausseCle = new ClientTest(base);
        fausseCle.cle = "mauvaise-cle";
        assertEquals(401, fausseCle.post("/api/soumissions/1/build", BUILD_OK).statusCode());
        // Sans la bonne clé, on n'apprend même pas si une révision existe
        assertEquals(401, fausseCle.post("/api/projets/code212-projets/revisions/" + "f".repeat(40) + "/build", "{}").statusCode());
        assertEquals(404, jenkins().post("/api/projets/code212-projets/revisions/" + "f".repeat(40) + "/build", BUILD_OK).statusCode());
    }

    @Test
    @DisplayName("Les règles métier répondent 409 : version en double, image non attestée, autre digest")
    void reglesMetier() throws Exception {
        var equipe = equipe();
        var encadrant = encadrant();
        assertEquals(201, equipe.post("/api/soumissions", depot("V2")).statusCode());
        assertEquals(409, equipe.post("/api/soumissions",
            "{\"projet\":\"code212-projets\",\"version\":\"V2\",\"revision\":\"" + "e".repeat(40) + "\"}").statusCode());
        assertEquals(409, equipe.post("/api/soumissions", depot("V3")).statusCode(), "même révision");
        assertEquals(200, jenkins().post(PAR_SHA + "/build", BUILD_OK).statusCode());
        var sansImage = encadrant.post("/api/soumissions/1/approbation", AUTORISATION);
        assertEquals(409, sansImage.statusCode());
        assertTrue(sansImage.body().contains("attesté"));
        assertEquals(200, jenkins().post(PAR_SHA + "/image", IMAGE).statusCode());
        assertEquals(409, encadrant.post("/api/soumissions/1/approbation", "{\"digest\":\"" + AUTRE_DIGEST + "\"}").statusCode());
        assertEquals(409, encadrant.post("/api/soumissions/1/label", "{\"label\":\"Code 212 Ready\"}").statusCode());
        assertEquals(400, equipe.post("/api/soumissions",
            "{\"projet\":\"code212-projets\",\"version\":\"V4\",\"revision\":\"abcdef1\"}").statusCode(), "SHA court");
    }

    @Test
    @DisplayName("Corps invalides : 400 avec un message, sans rien écrire")
    void corpsInvalides() throws Exception {
        var equipe = equipe();
        equipe.post("/api/soumissions", depot("V2"));
        var jenkins = jenkins();
        String[] mauvais = {
            "{\"commit\":\"" + SHA + "\",\"buildNumber\":10,\"passed\":\"true\"}",
            "{\"commit\":\"" + SHA + "\",\"passed\":true}",
            "{\"commit\":\"" + SHA + "\",\"buildNumber\":-3,\"passed\":true}",
            "{\"commit\":\"" + SHA + "\",\"buildNumber\":1.5,\"passed\":true}",
            "{\"commit\":42,\"buildNumber\":10,\"passed\":true}",
            "[1,2]", "{pas du json", "\"texte\"",
        };
        for (String corps : mauvais) {
            var r = jenkins.post(PAR_SHA + "/build", corps);
            assertEquals(400, r.statusCode(), corps);
            assertTrue(r.body().contains("\"erreur\""), corps);
        }
        assertEquals(400, jenkins.post(PAR_SHA + "/recette", "{\"digestObserve\":\"" + DIGEST + "\"}").statusCode());
        assertEquals(400, jenkins.post(PAR_SHA + "/build", "{\"x\":\"" + "a".repeat(70_000) + "\"}").statusCode());
        assertEquals(400, equipe.post("/api/soumissions",
            "{\"projet\":\"code212-projets\",\"version\":\"V5\",\"revision\":\"" + "b".repeat(40) + "\",\"commitLe\":\"hier\"}").statusCode());
        assertTrue(equipe.get("/api/soumissions/1").body().contains("\"statut\":\"VERIFYING\""));
    }

    @Test
    @DisplayName("Une écriture doit être en JSON (pas de formulaire d'un autre site)")
    void jsonObligatoire() throws Exception {
        var equipe = equipe();
        assertEquals(400, equipe.postTexte("/api/soumissions", depot("V2")).statusCode());
        assertEquals(400, new ClientTest(base).postTexte("/auth/connexion", "{\"email\":\"a@uca.ac.ma\"}").statusCode());
        assertEquals(201, equipe.post("/api/soumissions", depot("V2")).statusCode());
        assertEquals(400, jenkins().postTexte(PAR_SHA + "/build", BUILD_OK).statusCode());
    }

    @Test
    @DisplayName("Méthodes et routes : 405 avec Allow, 404 pour une route ou une action inconnue")
    void methodesEtRoutes() throws Exception {
        var c = new ClientTest(base);
        var supprimer = c.envoyer("DELETE", "/api/soumissions");
        assertEquals(405, supprimer.statusCode());
        assertEquals("POST", supprimer.headers().firstValue("Allow").orElse(""));
        assertEquals(405, c.post("/api/evenements", "{}").statusCode());
        assertEquals(405, c.post("/api/metriques", "{}").statusCode());
        assertEquals(405, c.get("/api/soumissions/1/build").statusCode());
        assertEquals(405, c.get("/auth/connexion").statusCode());
        assertEquals(404, c.get("/api/inconnu").statusCode());
        assertEquals(404, c.get("/api/soumissions/1/build/encore").statusCode());
        assertEquals(400, c.get("/api/soumissions/abc").statusCode());
        assertEquals(404, c.get("/api/soumissions/99").statusCode());
        assertEquals(404, jenkins().post("/api/soumissions/1/supprimer", "{}").statusCode());
        assertEquals(404, c.get("/auth/inconnu").statusCode());
    }

    @Test
    @DisplayName("Connexion, /auth/moi, déconnexion ; inscription hors UCA ou encadrant non déclaré refusée")
    void cycleDeSession() throws Exception {
        equipe();
        var c = new ClientTest(base);
        assertEquals(401, c.post("/auth/connexion", "{\"email\":\"equipe.c@uca.ac.ma\",\"motDePasse\":\"faux-mot-de-passe\"}").statusCode());
        assertEquals(200, c.post("/auth/connexion", "{\"email\":\"equipe.c@uca.ac.ma\",\"motDePasse\":\"motdepasse-solide\"}").statusCode());
        var moi = c.get("/auth/moi");
        assertEquals(200, moi.statusCode());
        assertTrue(moi.body().contains("\"role\":\"EQUIPE\""));
        assertFalse(moi.body().contains("empreinte"));
        assertEquals(200, c.post("/auth/deconnexion", "{}").statusCode());
        assertEquals(401, c.get("/auth/moi").statusCode());
        assertEquals(400, new ClientTest(base).post("/auth/inscription",
            "{\"nom\":\"X\",\"email\":\"x@gmail.com\",\"motDePasse\":\"motdepasse-solide\"}").statusCode());
        var imposteur = new ClientTest(base).post("/auth/inscription",
            "{\"nom\":\"X\",\"email\":\"imposteur@uca.ma\",\"motDePasse\":\"motdepasse-solide\"}");
        assertEquals(400, imposteur.statusCode());
        assertTrue(imposteur.body().contains("pas déclarée"));
        assertEquals(409, new ClientTest(base).post("/auth/inscription",
            "{\"nom\":\"Y\",\"email\":\"equipe.c@uca.ac.ma\",\"motDePasse\":\"motdepasse-solide\"}").statusCode());
        String config = new ClientTest(base).get("/auth/config").body();
        assertTrue(config.contains("\"google\":false"));
        assertTrue(config.contains("\"inscriptionEncadrant\":true"));
    }

    @Test
    @DisplayName("Pages : l'application demande une session, l'espace encadrant le rôle encadrant")
    void pagesProtegees() throws Exception {
        var anonyme = new ClientTest(base);
        assertEquals(200, anonyme.get("/").statusCode());
        assertEquals(200, anonyme.get("/connexion.html").statusCode());
        assertEquals(200, anonyme.get("/img/logo-code212.png").statusCode());
        var r = anonyme.get("/versions.html?depot=1");
        assertEquals(302, r.statusCode());
        assertEquals("/connexion.html?suite=%2Fversions.html%3Fdepot%3D1", r.headers().firstValue("Location").orElse(""));
        assertEquals(302, anonyme.get("/encadrant.html").statusCode());
        var equipe = equipe();
        assertEquals(200, equipe.get("/versions.html").statusCode());
        var refus = equipe.get("/encadrant.html");
        assertEquals(302, refus.statusCode());
        assertEquals("/accueil.html?refuse=encadrant", refus.headers().firstValue("Location").orElse(""));
        assertEquals(302, equipe.get("/connexion.html").statusCode());
        assertEquals(200, encadrant().get("/encadrant.html").statusCode());
        for (String chemin : new String[] {"/../pom.xml", "/img/", "/web/index.html", "/Index.html", "/index"}) {
            assertEquals(404, anonyme.get(chemin).statusCode(), chemin);
        }
        assertEquals(404, anonyme.post("/index.html", "{}").statusCode());
    }

    @Test
    @DisplayName("Sans clé configurée, aucun résultat de Jenkins n'est accepté (503) et les rôles restent séparés")
    void sansCleJenkins() throws Exception {
        demarrer(null);
        equipe().post("/api/soumissions", depot("V2"));
        var sansCle = new ClientTest(base);
        var r = sansCle.post(PAR_SHA + "/build", BUILD_OK);
        assertEquals(503, r.statusCode());
        assertTrue(r.body().contains("CLE_API_JENKINS"));
        sansCle.cle = "nimporte-quoi";
        assertEquals(503, sansCle.post(PAR_SHA + "/build", BUILD_OK).statusCode());
        assertEquals(401, sansCle.post("/api/soumissions/1/approbation", AUTORISATION).statusCode());
        assertTrue(sansCle.get("/api/soumissions/1").body().contains("\"statut\":\"VERIFYING\""));
    }
}
