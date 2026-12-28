package ma.uca.code212.soumissions;

import java.time.Instant;
import java.util.Objects;

/**
 * Une version déposée au Centre Code 212 : un projet, un numéro de version et le SHA exact du commit.
 * Le build, l'image attestée, le digest approuvé et le Product Label restent liés à cette révision.
 *
 * <p>Valeur immuable : chaque transition renvoie une nouvelle soumission, que le service enregistre
 * seulement après avoir vérifié toutes les règles. Les règles elles-mêmes sont dans
 * {@link ServiceSoumissions}.
 */
public final class Soumission {
    private final long id;
    private final String projet;
    private final String version;
    private final String revision;
    private final Instant soumiseLe;
    private final String soumisePar;
    private final Statut statut;
    private final Integer buildNumber;
    private final Boolean buildPassed;
    private final String digestAtteste;
    private final String digestApprouve;
    private final String digestDeploye;
    private final String productLabel;

    /** Une ligne de la table soumission : un paramètre par colonne. */
    public Soumission(long id, String projet, String version, String revision, Instant soumiseLe, String soumisePar,
                      Statut statut, Integer buildNumber, Boolean buildPassed, String digestAtteste,
                      String digestApprouve, String digestDeploye, String productLabel) {
        this.id = id;
        this.projet = Objects.requireNonNull(projet);
        this.version = Objects.requireNonNull(version);
        this.revision = Objects.requireNonNull(revision);
        this.soumiseLe = Objects.requireNonNull(soumiseLe);
        this.soumisePar = soumisePar;
        this.statut = Objects.requireNonNull(statut);
        this.buildNumber = buildNumber;
        this.buildPassed = buildPassed;
        this.digestAtteste = digestAtteste;
        this.digestApprouve = digestApprouve;
        this.digestDeploye = digestDeploye;
        this.productLabel = productLabel;
    }

    /** État initial d'une version déposée par une équipe : VERIFYING. */
    public static Soumission nouvelle(long id, String projet, String version, String revision, Instant le, String par) {
        return new Soumission(id, projet, version, revision, le, par, Statut.VERIFYING,
            null, null, null, null, null, null);
    }

    Soumission avecBuild(int numero, boolean passed) {
        return new Soumission(id, projet, version, revision, soumiseLe, soumisePar,
            passed ? Statut.VERIFIED : Statut.TO_FIX, numero, passed, digestAtteste, digestApprouve, digestDeploye,
            productLabel);
    }

    Soumission avecImageAttestee(String digest) {
        return new Soumission(id, projet, version, revision, soumiseLe, soumisePar,
            statut, buildNumber, buildPassed, digest, digestApprouve, digestDeploye, productLabel);
    }

    Soumission approuvee(String digest) {
        return new Soumission(id, projet, version, revision, soumiseLe, soumisePar,
            Statut.DEPLOYING, buildNumber, buildPassed, digestAtteste, digest, digestDeploye, productLabel);
    }

    Soumission apresRecette(String digestObserve, boolean succes) {
        return new Soumission(id, projet, version, revision, soumiseLe, soumisePar,
            succes ? Statut.READY : Statut.DEPLOY_FAILED, buildNumber, buildPassed, digestAtteste, digestApprouve,
            digestObserve, productLabel);
    }

    Soumission labellisee(String label) {
        return new Soumission(id, projet, version, revision, soumiseLe, soumisePar,
            statut, buildNumber, buildPassed, digestAtteste, digestApprouve, digestDeploye, label);
    }

    public long id() { return id; }
    public String projet() { return projet; }
    public String version() { return version; }
    public String revision() { return revision; }
    public Instant soumiseLe() { return soumiseLe; }
    /** Adresse de l'équipe qui a déposé la version (nulle pour un dépôt antérieur aux comptes). */
    public String soumisePar() { return soumisePar; }
    public Statut statut() { return statut; }
    public Integer buildNumber() { return buildNumber; }
    public Boolean buildPassed() { return buildPassed; }
    /** Digest de l'image construite et contrôlée par Jenkins pour ce build (provenance). */
    public String digestAtteste() { return digestAtteste; }
    public String digestApprouve() { return digestApprouve; }
    public String digestDeploye() { return digestDeploye; }
    public String productLabel() { return productLabel; }
}
