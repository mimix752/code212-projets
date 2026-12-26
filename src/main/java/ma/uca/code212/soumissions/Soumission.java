package ma.uca.code212.soumissions;

import java.time.Instant;
import java.util.Objects;

/**
 * Une version déposée au Centre Code 212 : un projet, un numéro de version et le SHA exact du commit.
 * Le build, le digest approuvé et le Product Label restent liés à cette révision.
 */
public final class Soumission {
    private final long id;
    private final String projet;
    private final String version;
    private final String revision;
    private final Instant soumiseLe;
    private Statut statut;
    private Integer buildNumber;
    private Boolean buildPassed;
    private String digestApprouve;
    private String digestDeploye;
    private String productLabel;

    public Soumission(long id, String projet, String version, String revision, Instant soumiseLe,
                      Statut statut, Integer buildNumber, Boolean buildPassed, String digestApprouve,
                      String digestDeploye, String productLabel) {
        this.id = id;
        this.projet = Objects.requireNonNull(projet);
        this.version = Objects.requireNonNull(version);
        this.revision = Objects.requireNonNull(revision);
        this.soumiseLe = Objects.requireNonNull(soumiseLe);
        this.statut = Objects.requireNonNull(statut);
        this.buildNumber = buildNumber;
        this.buildPassed = buildPassed;
        this.digestApprouve = digestApprouve;
        this.digestDeploye = digestDeploye;
        this.productLabel = productLabel;
    }

    public static Soumission nouvelle(long id, String projet, String version, String revision, Instant le) {
        return new Soumission(id, projet, version, revision, le, Statut.VERIFYING,
            null, null, null, null, null);
    }


    void appliquerBuild(int numero, boolean passed) {
        this.buildNumber = numero;
        this.buildPassed = passed;
        this.statut = passed ? Statut.VERIFIED : Statut.TO_FIX;
    }

    void approuver(String digest) {
        this.digestApprouve = digest;
        this.statut = Statut.DEPLOYING;
    }

    void terminerRecette(String digestObserve, boolean succes) {
        this.digestDeploye = digestObserve;
        this.statut = succes ? Statut.READY : Statut.DEPLOY_FAILED;
    }

    void attribuerLabel(String label) {
        this.productLabel = label;
    }

    public long id() { return id; }
    public String projet() { return projet; }
    public String version() { return version; }
    public String revision() { return revision; }
    public Instant soumiseLe() { return soumiseLe; }
    public Statut statut() { return statut; }
    public Integer buildNumber() { return buildNumber; }
    public Boolean buildPassed() { return buildPassed; }
    public String digestApprouve() { return digestApprouve; }
    public String digestDeploye() { return digestDeploye; }
    public String productLabel() { return productLabel; }
}
