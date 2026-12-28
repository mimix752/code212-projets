package ma.uca.code212.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import ma.uca.code212.mesure.LigneEvenement;
import ma.uca.code212.mesure.MesureLivraison;
import ma.uca.code212.soumissions.Evenement;
import ma.uca.code212.soumissions.ResultatBuild;
import ma.uca.code212.soumissions.ServiceSoumissions;
import ma.uca.code212.soumissions.Soumission;

/**
 * API JSON de la plateforme :
 * <pre>
 * GET  /api/soumissions                     liste                                   (tous)
 * GET  /api/soumissions/{id}                une version                             (tous)
 * POST /api/soumissions                     {projet, version, revision, commitLe?}  (équipe)
 * POST /api/soumissions/{id}/build          {commit, buildNumber, passed}           (Jenkins)
 * POST /api/soumissions/{id}/image          {digest, buildNumber}                   (Jenkins)
 * POST /api/soumissions/{id}/approbation    {digest}                                (encadrant)
 * POST /api/soumissions/{id}/recette        {digestObserve, santeOk}                (Jenkins)
 * POST /api/soumissions/{id}/label          {label}                                 (encadrant)
 * GET  /api/projets/{projet}/revisions/{sha}                                        (tous)
 * POST /api/projets/{projet}/revisions/{sha}/{action}   mêmes actions, par SHA      (Jenkins, encadrant)
 * GET  /api/approbations/{digest}           soumission dont ce digest est autorisé  (barrière de recette)
 * GET  /api/evenements | /api/evenements.csv | /api/metriques
 * </pre>
 * Les lectures sont ouvertes. Chaque écriture vérifie l'acteur avant toute recherche (401 sans
 * preuve, 403 avec un rôle qui n'a pas ce droit) : voir {@link Acces}.
 */
public final class ApiSoumissions implements HttpHandler {
    private final ServiceSoumissions service;
    private final Acces acces;

    public ApiSoumissions(ServiceSoumissions service, Acces acces) {
        this.service = service;
        this.acces = acces;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try (ex) {
            try {
                String chemin = ex.getRequestURI().getPath();
                Object reponse = router(chemin.replaceAll("/+$", "").split("/"), ex);
                if (reponse instanceof String texte) {
                    Http.envoyer(ex, 200, "text/csv; charset=UTF-8", texte.getBytes(StandardCharsets.UTF_8));
                } else {
                    boolean depot = ex.getRequestMethod().equals("POST") && chemin.equals("/api/soumissions");
                    Http.json(ex, depot ? 201 : 200, reponse);
                }
            } catch (RuntimeException e) {
                Http.repondreErreur(ex, e);
            }
        }
    }

    /** p[0]="" p[1]="api" p[2]=ressource … */
    private Object router(String[] p, HttpExchange ex) throws IOException {
        if (p.length < 3) {
            throw new NoSuchElementException("Route inconnue");
        }
        return switch (p[2]) {
            case "soumissions" -> soumissions(p, ex);
            case "projets" -> parRevision(p, ex);
            case "approbations" -> {
                // GET /api/approbations/{digest} : la soumission dont ce digest a été autorisé par l'encadrant
                exigerLongueur(p, 4);
                Http.exigerMethode(ex, "GET");
                yield vue(service.trouverParDigestApprouve(p[3]));
            }
            case "evenements" -> {
                exigerLongueur(p, 3);
                Http.exigerMethode(ex, "GET");
                yield service.evenements();
            }
            case "evenements.csv" -> {
                exigerLongueur(p, 3);
                Http.exigerMethode(ex, "GET");
                yield csv(service.evenements());
            }
            case "metriques" -> {
                exigerLongueur(p, 3);
                Http.exigerMethode(ex, "GET");
                yield metriques();
            }
            default -> throw new NoSuchElementException("Route inconnue");
        };
    }

    private Object soumissions(String[] p, HttpExchange ex) throws IOException {
        if (p.length == 3) {
            if (ex.getRequestMethod().equals("GET")) {
                return service.lister().stream().map(ApiSoumissions::vue).toList();
            }
            Http.exigerMethode(ex, "POST");
            String equipe = acces.exigerEquipe(ex).email();
            JsonNode b = Http.corpsJson(ex);
            String commitLe = Http.texte(b, "commitLe");
            return vue(service.soumettre(Http.texte(b, "projet"), Http.texte(b, "version"), Http.texte(b, "revision"),
                commitLe == null || commitLe.isBlank() ? null : instant(commitLe), equipe));
        }
        long id = identifiant(p[3]);
        if (p.length == 4) {
            Http.exigerMethode(ex, "GET");
            return vue(service.trouver(id));
        }
        exigerLongueur(p, 5);
        Http.exigerMethode(ex, "POST");
        String acteur = autoriser(p[4], ex);
        return vue(appliquer(id, p[4], acteur, Http.corpsJson(ex)));
    }

    /** Jenkins ne connaît que le SHA qu'il construit : il retrouve la soumission par sa révision. */
    private Object parRevision(String[] p, HttpExchange ex) throws IOException {
        // GET  /api/projets/{projet}/revisions/{sha}
        // POST /api/projets/{projet}/revisions/{sha}/{action}
        if (p.length < 6 || p.length > 7 || !p[4].equals("revisions")) {
            throw new NoSuchElementException("Route inconnue");
        }
        if (p.length == 6) {
            Http.exigerMethode(ex, "GET");
            return vue(service.trouverParRevision(p[3], p[5]));
        }
        Http.exigerMethode(ex, "POST");
        String acteur = autoriser(p[6], ex);
        JsonNode corps = Http.corpsJson(ex);
        return vue(appliquer(service.trouverParRevision(p[3], p[5]).id(), p[6], acteur, corps));
    }

    /**
     * Qui peut faire l'action, vérifié avant de chercher la soumission pour ne rien révéler.
     *
     * @return l'acteur enregistré dans le journal
     */
    private String autoriser(String action, HttpExchange ex) {
        return switch (action) {
            case "build", "image", "recette" -> {
                acces.exigerJenkins(ex);
                yield ServiceSoumissions.JENKINS;
            }
            case "approbation", "label" -> acces.exigerEncadrant(ex).email();
            default -> throw new NoSuchElementException("Action inconnue : " + action);
        };
    }

    private Soumission appliquer(long id, String action, String acteur, JsonNode b) {
        return switch (action) {
            case "build" -> service.enregistrerBuild(id, new ResultatBuild(Http.texte(b, "commit"),
                Http.entierPositif(b, "buildNumber"), Http.booleen(b, "passed")));
            case "image" -> service.attesterImage(id, Http.texte(b, "digest"), Http.entierPositif(b, "buildNumber"));
            case "approbation" -> service.approuver(id, Http.texte(b, "digest"), acteur);
            case "recette" -> service.terminerRecette(id, Http.texte(b, "digestObserve"), Http.booleen(b, "santeOk"));
            case "label" -> service.attribuerLabel(id, Http.texte(b, "label"), acteur);
            default -> throw new NoSuchElementException("Action inconnue : " + action);
        };
    }

    private Map<String, Object> metriques() {
        var r = MesureLivraison.calculer(lignes(service.evenements()), null, null);
        var m = new LinkedHashMap<String, Object>();
        m.put("delais", r.delais().stream().map(d -> Map.of("version", d.version(), "revision", d.revision(),
            "minutes", d.minutes())).toList());
        m.put("exclues", r.exclues());
        m.put("livraisons", r.livraisons());
        m.put("frequenceParJour", r.frequenceParJour());
        m.put("rapport", MesureLivraison.rapport(r));
        return m;
    }

    /** Export au format du CSV d'exemple du chantier 06 (mêmes colonnes, lu par MesureLivraison). */
    public static String csv(List<Evenement> evenements) {
        var sb = new StringBuilder("horodatage,projet,version,revision,evenement,build,digest\n");
        for (var e : evenements) {
            sb.append(e.horodatage()).append(',').append(e.projet()).append(',').append(e.version()).append(',')
                .append(e.revision()).append(',').append(e.type()).append(',')
                .append(e.build() == null ? "" : e.build()).append(',')
                .append(e.digest() == null ? "" : e.digest()).append('\n');
        }
        return sb.toString();
    }

    private static List<LigneEvenement> lignes(List<Evenement> evenements) {
        return evenements.stream().map(e -> new LigneEvenement(e.horodatage(), e.projet(), e.version(), e.revision(),
            e.type().name(), e.build() == null ? "" : e.build().toString(), e.digest() == null ? "" : e.digest())).toList();
    }

    static Map<String, Object> vue(Soumission s) {
        var m = new LinkedHashMap<String, Object>();
        m.put("id", s.id());
        m.put("projet", s.projet());
        m.put("version", s.version());
        m.put("revision", s.revision());
        m.put("soumiseLe", s.soumiseLe());
        m.put("soumisePar", s.soumisePar());
        m.put("statut", s.statut());
        m.put("buildNumber", s.buildNumber());
        m.put("buildPassed", s.buildPassed());
        m.put("digestAtteste", s.digestAtteste());
        m.put("digestApprouve", s.digestApprouve());
        m.put("digestDeploye", s.digestDeploye());
        m.put("productLabel", s.productLabel());
        return m;
    }

    /** Accepte 2026-12-26T10:15:00Z comme 2026-12-26T11:15:00+01:00 (sortie de git log --format=%cI). */
    private static Instant instant(String texte) {
        try {
            return OffsetDateTime.parse(texte.trim()).toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Horodatage ISO 8601 invalide : " + texte);
        }
    }

    private static long identifiant(String texte) {
        try {
            return Long.parseLong(texte);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Identifiant de soumission invalide : " + texte);
        }
    }

    private static void exigerLongueur(String[] p, int longueur) {
        if (p.length != longueur) {
            throw new NoSuchElementException("Route inconnue");
        }
    }
}
