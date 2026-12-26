package ma.uca.code212.soumissions;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.regex.Pattern;

/**
 * Règles du parcours : VERIFYING → TO_FIX | VERIFIED → DEPLOYING → READY | DEPLOY_FAILED,
 * puis Product Label pour une version READY uniquement.
 */
public final class ServiceSoumissions {
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{7,40}");
    private static final Pattern DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");

    private final DepotSoumissions depot;
    private final Clock horloge;

    public ServiceSoumissions(DepotSoumissions depot, Clock horloge) {
        this.depot = depot;
        this.horloge = horloge;
    }

    public ServiceSoumissions(DepotSoumissions depot) {
        this(depot, Clock.systemUTC());
    }

    /** Une équipe dépose une version en indiquant le SHA du commit : état initial VERIFYING. */
    public synchronized Soumission soumettre(String projet, String version, String revision) {
        return soumettre(projet, version, revision, null);
    }

    /**
     * Variante qui enregistre aussi l'heure du commit (git log -1 --format=%cI) :
     * c'est le point de départ du délai commit → recette du chantier 06.
     */
    public synchronized Soumission soumettre(String projet, String version, String revision, Instant commitLe) {
        exiger(projet != null && !projet.isBlank(), "Projet obligatoire");
        exiger(version != null && !version.isBlank(), "Version obligatoire");
        exiger(revision != null && SHA.matcher(revision).matches(),
            "Révision invalide : SHA Git en hexadécimal minuscule attendu");
        var s = depot.creer(projet.trim(), version.trim(), revision, horloge.instant());
        if (commitLe != null) {
            depot.ajouterEvenement(new Evenement(commitLe, s.id(), s.projet(), s.version(), s.revision(),
                TypeEvenement.COMMIT, null, null, "Horodatage du commit Git"));
        }
        tracer(s, TypeEvenement.SOUMISSION, null, null, "Version déposée");
        return s;
    }

    /**
     * Jenkins publie le résultat d'un build. Le résultat doit concerner exactement le commit soumis.
     * La répétition du même résultat est idempotente ; un résultat contradictoire est refusé.
     */
    public synchronized Soumission enregistrerBuild(long id, ResultatBuild resultat) {
        var s = trouver(id);
        exiger(resultat != null && resultat.commit() != null, "Résultat de build sans commit");
        if (!s.revision().equals(resultat.commit())) {
            throw new IllegalArgumentException("Build " + resultat.buildNumber()
                + " associé au commit " + resultat.commit() + " et non à la révision soumise " + s.revision());
        }
        if (s.buildNumber() != null) {
            boolean identique = s.buildNumber() == resultat.buildNumber()
                && s.buildPassed() == resultat.passed();
            if (identique) {
                return s;
            }
            throw new IllegalStateException("Un résultat différent est déjà enregistré pour "
                + s.version() + " (build " + s.buildNumber() + ")");
        }
        exigerStatut(s, Statut.VERIFYING);
        s.appliquerBuild(resultat.buildNumber(), resultat.passed());
        depot.mettreAJour(s);
        tracer(s, resultat.passed() ? TypeEvenement.BUILD_OK : TypeEvenement.BUILD_ECHEC,
            resultat.buildNumber(), null, resultat.passed() ? "Contrôles passés" : "Contrôles en échec");
        return s;
    }

    /** L'encadrant autorise l'image attestée d'une version vérifiée. Le digest approuvé est conservé. */
    public synchronized Soumission approuver(long id, String digest) {
        var s = trouver(id);
        exiger(digest != null && DIGEST.matcher(digest).matches(), "Digest invalide : sha256:<64 hex> attendu");
        exigerStatut(s, Statut.VERIFIED);
        s.approuver(digest);
        depot.mettreAJour(s);
        tracer(s, TypeEvenement.APPROBATION, s.buildNumber(), digest, "Image attestée autorisée");
        return s;
    }

    /** La recette compare le digest réellement lancé au digest approuvé et vérifie /health. */
    public synchronized Soumission terminerRecette(long id, String digestObserve, boolean santeOk) {
        var s = trouver(id);
        exigerStatut(s, Statut.DEPLOYING);
        boolean digestConforme = s.digestApprouve().equals(digestObserve);
        boolean succes = digestConforme && santeOk;
        s.terminerRecette(digestObserve, succes);
        depot.mettreAJour(s);
        String detail = succes ? "Digest conforme et service en bonne santé"
            : !digestConforme ? "Digest déployé différent du digest approuvé" : "Service en mauvaise santé";
        tracer(s, succes ? TypeEvenement.RECETTE_OK : TypeEvenement.RECETTE_ECHEC,
            s.buildNumber(), digestObserve, detail);
        return s;
    }

    /** Le validateur de démo attribue le Product Label, uniquement à une version READY. */
    public synchronized Soumission attribuerLabel(long id, String label) {
        var s = trouver(id);
        exiger(label != null && !label.isBlank(), "Product Label obligatoire");
        exigerStatut(s, Statut.READY);
        exiger(s.productLabel() == null, "Un Product Label est déjà attribué à " + s.version());
        s.attribuerLabel(label.trim());
        depot.mettreAJour(s);
        tracer(s, TypeEvenement.LABEL, s.buildNumber(), s.digestDeploye(),
            "Product Label « " + label.trim() + " »");
        return s;
    }

    public List<Soumission> lister() {
        return depot.lister();
    }

    public List<Evenement> evenements() {
        return depot.evenements();
    }

    /** Retrouve la soumission d'un projet à partir du SHA : c'est ainsi que Jenkins publie ses résultats. */
    public Soumission trouverParRevision(String projet, String revision) {
        return depot.trouverParRevision(projet, revision).orElseThrow(() -> new NoSuchElementException(
            "Aucune soumission du projet " + projet + " pour la révision " + revision));
    }

    /** Barrière de recette : seul un digest autorisé par l'encadrant peut être déployé. */
    public Soumission trouverParDigestApprouve(String digest) {
        return depot.lister().stream()
            .filter(s -> digest.equals(s.digestApprouve()))
            .findFirst()
            .orElseThrow(() -> new NoSuchElementException("Aucune image autorisée pour le digest " + digest));
    }

    public Soumission trouver(long id) {
        return depot.trouver(id).orElseThrow(() -> new NoSuchElementException("Soumission " + id + " introuvable"));
    }

    private void tracer(Soumission s, TypeEvenement type, Integer build, String digest, String detail) {
        depot.ajouterEvenement(new Evenement(horloge.instant(), s.id(), s.projet(), s.version(),
            s.revision(), type, build, digest, detail));
    }

    private static void exigerStatut(Soumission s, Statut attendu) {
        if (s.statut() != attendu) {
            throw new IllegalStateException(s.version() + " est " + s.statut()
                + " : l'état " + attendu + " est requis");
        }
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
