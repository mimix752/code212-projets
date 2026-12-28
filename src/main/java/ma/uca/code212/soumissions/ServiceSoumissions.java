package ma.uca.code212.soumissions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Règles du parcours d'une version :
 * <pre>
 * équipe     soumettre        → VERIFYING
 * Jenkins    enregistrerBuild → TO_FIX | VERIFIED        (le build concerne exactement le SHA soumis)
 * Jenkins    attesterImage    → VERIFIED + image attestée (l'image vient de ce build, digest contrôlé)
 * encadrant  approuver        → DEPLOYING                 (uniquement le digest attesté)
 * Jenkins    terminerRecette  → READY | DEPLOY_FAILED     (digest lancé = digest approuvé, /health ok)
 * encadrant  attribuerLabel   → Product Label             (uniquement READY, une seule fois)
 * </pre>
 * Qui a le droit d'appeler chaque méthode est vérifié par la couche web ; le service enregistre
 * l'acteur de chaque transition dans le journal des événements.
 */
public final class ServiceSoumissions {
    /** Acteur des transitions publiées par le pipeline. */
    public static final String JENKINS = "jenkins";
    public static final int LONGUEUR_LABEL = 80;

    private static final Pattern PROJET = Pattern.compile("[a-z0-9][a-z0-9._-]{0,119}");
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,39}");
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");
    /** Tolérance d'horloge entre le poste qui a fait le commit et la plateforme. */
    private static final Duration DECALAGE_TOLERE = Duration.ofMinutes(5);

    private final DepotSoumissions depot;
    private final Clock horloge;

    public ServiceSoumissions(DepotSoumissions depot, Clock horloge) {
        this.depot = Objects.requireNonNull(depot);
        this.horloge = Objects.requireNonNull(horloge);
    }

    public ServiceSoumissions(DepotSoumissions depot) {
        this(depot, Clock.systemUTC());
    }

    /**
     * Une équipe dépose une version en indiquant le SHA complet du commit : état initial VERIFYING.
     *
     * @param commitLe heure du commit (git log -1 --format=%cI), point de départ du délai du chantier 06 ;
     *                 facultative
     * @param par      adresse de l'équipe
     */
    public synchronized Soumission soumettre(String projet, String version, String revision, Instant commitLe,
                                             String par) {
        exiger(projet != null && PROJET.matcher(projet.trim()).matches(),
            "Projet invalide : minuscules, chiffres, point, tiret ou souligné (120 caractères au plus)");
        exiger(version != null && VERSION.matcher(version.trim()).matches(),
            "Version invalide : lettres, chiffres, point, tiret ou souligné (40 caractères au plus), par exemple V2");
        exiger(revision != null && SHA.matcher(revision).matches(),
            "Révision invalide : SHA complet du commit attendu (40 caractères hexadécimaux, git rev-parse HEAD)");
        exiger(par != null && !par.isBlank(), "Auteur du dépôt obligatoire");
        Instant maintenant = horloge.instant();
        exiger(commitLe == null || !commitLe.isAfter(maintenant.plus(DECALAGE_TOLERE)),
            "L'heure du commit est dans le futur");
        String p = projet.trim();
        String v = version.trim();
        if (depot.trouverParVersion(p, v).isPresent()) {
            throw new VersionDejaSoumiseException(p, v);
        }
        var s = depot.creer(p, v, revision, maintenant, par);
        if (commitLe != null) {
            depot.ajouterEvenement(new Evenement(commitLe, s.id(), s.projet(), s.version(), s.revision(),
                TypeEvenement.COMMIT, null, null, "Horodatage du commit Git", null));
        }
        tracer(s, TypeEvenement.SOUMISSION, null, null, "Version déposée", par);
        return s;
    }

    /**
     * Jenkins publie le résultat d'un build. Le résultat doit concerner exactement le commit soumis,
     * et un numéro de build n'appartient qu'à une révision du projet. La répétition du même résultat
     * est idempotente ; un résultat différent est refusé.
     */
    public synchronized Soumission enregistrerBuild(long id, ResultatBuild resultat) {
        exiger(resultat != null && resultat.commit() != null, "Résultat de build sans commit");
        exiger(resultat.buildNumber() > 0, "Numéro de build invalide : entier positif attendu");
        var s = trouver(id);
        if (!s.revision().equals(resultat.commit())) {
            throw new IllegalArgumentException("Build " + resultat.buildNumber()
                + " associé au commit " + resultat.commit() + " et non à la révision soumise " + s.revision());
        }
        if (s.buildNumber() != null) {
            if (s.buildNumber() == resultat.buildNumber() && s.buildPassed() == resultat.passed()) {
                return s;
            }
            throw new TransitionRefuseeException("Un résultat différent est déjà enregistré pour "
                + s.version() + " (build " + s.buildNumber() + ")");
        }
        exigerStatut(s, Statut.VERIFYING);
        var memeBuild = depot.lister().stream()
            .filter(o -> o.id() != s.id() && o.projet().equals(s.projet())
                && Integer.valueOf(resultat.buildNumber()).equals(o.buildNumber()))
            .findFirst();
        if (memeBuild.isPresent()) {
            throw new TransitionRefuseeException("Le build " + resultat.buildNumber()
                + " est déjà associé à " + memeBuild.get().version() + " (" + memeBuild.get().revision() + ")");
        }
        var apres = s.avecBuild(resultat.buildNumber(), resultat.passed());
        depot.mettreAJour(apres);
        tracer(apres, resultat.passed() ? TypeEvenement.BUILD_OK : TypeEvenement.BUILD_ECHEC,
            resultat.buildNumber(), null, resultat.passed() ? "Contrôles passés" : "Contrôles en échec", JENKINS);
        return apres;
    }

    /**
     * Jenkins publie l'image qu'il a construite pour ce build, après avoir contrôlé son digest et
     * produit sa provenance. C'est la seule image que l'encadrant pourra autoriser.
     */
    public synchronized Soumission attesterImage(long id, String digest, int buildNumber) {
        exigerDigest(digest);
        var s = trouver(id);
        if (s.digestAtteste() != null) {
            if (s.digestAtteste().equals(digest) && Objects.equals(s.buildNumber(), buildNumber)) {
                return s;
            }
            throw new TransitionRefuseeException("Une autre image est déjà attestée pour " + s.version()
                + " : " + s.digestAtteste());
        }
        exigerStatut(s, Statut.VERIFIED);
        if (!Objects.equals(s.buildNumber(), buildNumber)) {
            throw new TransitionRefuseeException("L'image vient du build " + buildNumber
                + " alors que " + s.version() + " a été vérifiée par le build " + s.buildNumber());
        }
        var apres = s.avecImageAttestee(digest);
        depot.mettreAJour(apres);
        tracer(apres, TypeEvenement.ATTESTATION, buildNumber, digest, "Image construite, digest contrôlé, provenance produite",
            JENKINS);
        return apres;
    }

    /**
     * L'encadrant autorise l'image attestée d'une version vérifiée. Le digest qu'il confirme doit être
     * celui que Jenkins a attesté, et un digest n'est autorisé que pour une seule version.
     */
    public synchronized Soumission approuver(long id, String digest, String par) {
        exigerDigest(digest);
        exiger(par != null && !par.isBlank(), "Auteur de l'autorisation obligatoire");
        var s = trouver(id);
        exigerStatut(s, Statut.VERIFIED);
        if (s.digestAtteste() == null) {
            throw new TransitionRefuseeException("Jenkins n'a pas encore attesté d'image pour " + s.version()
                + " : l'autorisation est possible après l'étape 03 du build " + s.buildNumber());
        }
        if (!s.digestAtteste().equals(digest)) {
            throw new TransitionRefuseeException("Ce digest n'est pas celui de l'image attestée par Jenkins pour "
                + s.version() + " (build " + s.buildNumber() + ")");
        }
        var dejaAutorisee = depot.trouverParDigestApprouve(digest);
        if (dejaAutorisee.isPresent()) {
            throw new TransitionRefuseeException("Ce digest est déjà autorisé pour " + dejaAutorisee.get().version());
        }
        var apres = s.approuvee(digest);
        depot.mettreAJour(apres);
        tracer(apres, TypeEvenement.APPROBATION, apres.buildNumber(), digest, "Image attestée autorisée", par);
        return apres;
    }

    /**
     * La recette compare le digest réellement lancé au digest approuvé et vérifie /health.
     *
     * @param digestObserve digest relevé sur le service lancé (« inconnu » si la recette n'a pas pu le lire)
     */
    public synchronized Soumission terminerRecette(long id, String digestObserve, boolean santeOk) {
        exiger(digestObserve != null && !digestObserve.isBlank() && digestObserve.length() <= 80,
            "Digest observé obligatoire (80 caractères au plus)");
        var s = trouver(id);
        exigerStatut(s, Statut.DEPLOYING);
        boolean digestConforme = s.digestApprouve().equals(digestObserve);
        boolean succes = digestConforme && santeOk;
        var apres = s.apresRecette(digestObserve, succes);
        depot.mettreAJour(apres);
        String detail;
        if (succes) {
            detail = "Digest conforme et service en bonne santé";
        } else if (!digestConforme) {
            detail = "Digest déployé différent du digest approuvé";
        } else {
            detail = "Service en mauvaise santé";
        }
        tracer(apres, succes ? TypeEvenement.RECETTE_OK : TypeEvenement.RECETTE_ECHEC,
            apres.buildNumber(), digestObserve, detail, JENKINS);
        return apres;
    }

    /** L'encadrant, qui est aussi le validateur de démo, attribue le Product Label à une version READY. */
    public synchronized Soumission attribuerLabel(long id, String label, String par) {
        exiger(label != null && !label.isBlank(), "Product Label obligatoire");
        String texte = label.trim();
        exiger(texte.length() <= LONGUEUR_LABEL && texte.chars().noneMatch(Character::isISOControl),
            "Product Label invalide (" + LONGUEUR_LABEL + " caractères au plus, sans retour à la ligne)");
        exiger(par != null && !par.isBlank(), "Auteur du label obligatoire");
        var s = trouver(id);
        exigerStatut(s, Statut.READY);
        if (s.productLabel() != null) {
            throw new TransitionRefuseeException("Un Product Label est déjà attribué à " + s.version());
        }
        var apres = s.labellisee(texte);
        depot.mettreAJour(apres);
        tracer(apres, TypeEvenement.LABEL, apres.buildNumber(), apres.digestDeploye(),
            "Product Label « " + texte + " »", par);
        return apres;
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
        return depot.trouverParDigestApprouve(digest)
            .orElseThrow(() -> new NoSuchElementException("Aucune image autorisée pour le digest " + digest));
    }

    public Soumission trouver(long id) {
        return depot.trouver(id).orElseThrow(() -> new NoSuchElementException("Soumission " + id + " introuvable"));
    }

    private void tracer(Soumission s, TypeEvenement type, Integer build, String digest, String detail, String acteur) {
        depot.ajouterEvenement(new Evenement(horloge.instant(), s.id(), s.projet(), s.version(),
            s.revision(), type, build, digest, detail, acteur));
    }

    private static void exigerStatut(Soumission s, Statut attendu) {
        if (s.statut() != attendu) {
            throw new TransitionRefuseeException(s.version() + " est " + s.statut()
                + " : l'état " + attendu + " est requis");
        }
    }

    private static void exigerDigest(String digest) {
        exiger(digest != null && DIGEST.matcher(digest).matches(), "Digest invalide : sha256:<64 hex> attendu");
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
