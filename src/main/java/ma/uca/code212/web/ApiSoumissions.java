package ma.uca.code212.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import ma.uca.code212.mesure.LigneEvenement;
import ma.uca.code212.mesure.MesureLivraison;
import ma.uca.code212.soumissions.Evenement;
import ma.uca.code212.soumissions.ResultatBuild;
import ma.uca.code212.soumissions.RevisionDejaSoumiseException;
import ma.uca.code212.soumissions.ServiceSoumissions;
import ma.uca.code212.soumissions.Soumission;

/**
 * API JSON de la plateforme :
 * <pre>
 * GET  /api/soumissions                     liste
 * POST /api/soumissions                     {projet, version, revision, commitLe?}
 * POST /api/soumissions/{id}/build          {commit, buildNumber, passed}       (Jenkins)
 * POST /api/soumissions/{id}/approbation    {digest}                            (encadrant)
 * POST /api/soumissions/{id}/recette        {digestObserve, santeOk}            (recette)
 * POST /api/soumissions/{id}/label          {label}                             (validateur de démo)
 * GET  /api/projets/{projet}/revisions/{sha}                                    (Jenkins, par SHA)
 * POST /api/projets/{projet}/revisions/{sha}/{build|approbation|recette}       (Jenkins, par SHA)
 * GET  /api/approbations/{digest}           soumission dont ce digest est autorisé (barrière de recette)
 * GET  /api/evenements | /api/evenements.csv
 * GET  /api/metriques
 * </pre>
 */
public final class ApiSoumissions implements HttpHandler {
    private final ServiceSoumissions service;

    public ApiSoumissions(ServiceSoumissions service) {
        this.service = service;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String chemin = ex.getRequestURI().getPath();
            String methode = ex.getRequestMethod();
            try {
                Object reponse = router(methode, chemin, ex);
                if (reponse instanceof String texte) {
                    envoyer(ex, 200, "text/csv; charset=UTF-8", texte.getBytes(StandardCharsets.UTF_8));
                } else {
                    json(ex, methode.equals("POST") && chemin.equals("/api/soumissions") ? 201 : 200, reponse);
                }
            } catch (NoSuchElementException e) {
                json(ex, 404, Map.of("erreur", e.getMessage()));
            } catch (RevisionDejaSoumiseException | IllegalStateException e) {
                json(ex, 409, Map.of("erreur", e.getMessage()));
            } catch (IllegalArgumentException e) {
                json(ex, 400, Map.of("erreur", e.getMessage()));
            } catch (MethodeInterdite e) {
                json(ex, 405, Map.of("erreur", "Méthode non autorisée"));
            }
        }
    }

    private Object router(String methode, String chemin, HttpExchange ex) throws IOException {
        String[] p = chemin.replaceAll("/+$", "").split("/");
        // p[0]="" p[1]="api" p[2]=ressource ...
        if (p.length < 3) {
            throw new NoSuchElementException("Route inconnue");
        }
        switch (p[2]) {
            case "soumissions" -> {
                if (p.length == 3) {
                    if (methode.equals("GET")) {
                        return service.lister().stream().map(ApiSoumissions::vue).toList();
                    }
                    exigerPost(methode);
                    JsonNode b = corps(ex);
                    Instant commitLe = b.hasNonNull("commitLe") ? instant(b.get("commitLe").asText()) : null;
                    return vue(service.soumettre(texte(b, "projet"), texte(b, "version"), texte(b, "revision"), commitLe));
                }
                long id = identifiant(p[3]);
                if (p.length == 4) {
                    return vue(service.trouver(id));
                }
                exigerPost(methode);
                return vue(appliquer(id, p[4], corps(ex)));
            }
            case "projets" -> {
                // GET  /api/projets/{projet}/revisions/{sha}
                // POST /api/projets/{projet}/revisions/{sha}/{action}
                if (p.length < 6 || p.length > 7 || !p[4].equals("revisions")) {
                    throw new NoSuchElementException("Route inconnue");
                }
                var soumission = service.trouverParRevision(p[3], p[5]);
                if (p.length == 6) {
                    return vue(soumission);
                }
                exigerPost(methode);
                return vue(appliquer(soumission.id(), p[6], corps(ex)));
            }
            case "approbations" -> {
                // GET /api/approbations/{digest} : la soumission dont ce digest a été autorisé par l'encadrant
                if (p.length != 4) {
                    throw new NoSuchElementException("Route inconnue");
                }
                return vue(service.trouverParDigestApprouve(p[3]));
            }
            case "evenements" -> {
                return service.evenements();
            }
            case "evenements.csv" -> {
                return csv(service.evenements());
            }
            case "metriques" -> {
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
            default -> throw new NoSuchElementException("Route inconnue");
        }
    }

    /** Une action d'acteur sur une soumission : Jenkins, encadrant, recette ou validateur. */
    private Soumission appliquer(long id, String action, JsonNode b) {
        return switch (action) {
            case "build" -> service.enregistrerBuild(id, new ResultatBuild(texte(b, "commit"),
                b.path("buildNumber").asInt(), b.path("passed").asBoolean()));
            case "approbation" -> service.approuver(id, texte(b, "digest"));
            case "recette" -> service.terminerRecette(id, texte(b, "digestObserve"), b.path("santeOk").asBoolean());
            case "label" -> service.attribuerLabel(id, texte(b, "label"));
            default -> throw new NoSuchElementException("Action inconnue : " + action);
        };
    }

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
        m.put("statut", s.statut());
        m.put("buildNumber", s.buildNumber());
        m.put("buildPassed", s.buildPassed());
        m.put("digestApprouve", s.digestApprouve());
        m.put("digestDeploye", s.digestDeploye());
        m.put("productLabel", s.productLabel());
        return m;
    }

    /** Accepte 2026-12-26T10:15:00Z comme 2026-12-26T11:15:00+01:00 (sortie de git log --format=%cI). */
    private static Instant instant(String texte) {
        try {
            return java.time.OffsetDateTime.parse(texte).toInstant();
        } catch (java.time.format.DateTimeParseException e) {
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

    private static JsonNode corps(HttpExchange ex) throws IOException {
        byte[] octets = ex.getRequestBody().readAllBytes();
        if (octets.length == 0) {
            throw new IllegalArgumentException("Corps JSON attendu");
        }
        try {
            return Json.MAPPER.readTree(octets);
        } catch (IOException e) {
            throw new IllegalArgumentException("JSON invalide");
        }
    }

    private static String texte(JsonNode b, String champ) {
        return b.hasNonNull(champ) ? b.get(champ).asText() : null;
    }

    private static void exigerPost(String methode) {
        if (!methode.equals("POST")) {
            throw new MethodeInterdite();
        }
    }

    private static final class MethodeInterdite extends RuntimeException {
    }

    private static void json(HttpExchange ex, int statut, Object valeur) throws IOException {
        envoyer(ex, statut, "application/json; charset=UTF-8", Json.MAPPER.writeValueAsBytes(valeur));
    }

    static void envoyer(HttpExchange ex, int statut, String type, byte[] octets) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(statut, octets.length);
        ex.getResponseBody().write(octets);
    }
}
