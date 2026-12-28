package ma.uca.code212.soumissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Chantier 01 : la persistance est testée contre une vraie base PostgreSQL éphémère
 * (Testcontainers). Les migrations Flyway de src/main/resources/db/migration sont appliquées
 * avant chaque test : une migration défectueuse fait échouer toute la classe, donc la CI.
 */
@Testcontainers
class DepotJdbcIT {
    static final String PROJET = "code212-projets";
    static final String SHA_V1 = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    static final String SHA_V2 = "2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c";
    static final String DIGEST = "sha256:" + "d".repeat(64);
    static final String EQUIPE = "equipe.a@uca.ac.ma";
    static final String ENCADRANT = "encadrant@uca.ma";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private DepotJdbc depot;
    private ServiceSoumissions service;

    @BeforeEach
    void preparer() throws Exception {
        try (var c = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var st = c.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public;");
        }
        depot = new DepotJdbc(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()).migrer();
        service = new ServiceSoumissions(depot);
    }

    @Test
    @DisplayName("SHA, statut, build, image attestée et digest sont persistés ; V1 et V2 restent séparées")
    void persisteV1EtV2Separement() {
        var v1 = service.soumettre(PROJET, "V1", SHA_V1, null, EQUIPE);
        service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false));
        var v2 = service.soumettre(PROJET, "V2", SHA_V2, null, EQUIPE);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.attesterImage(v2.id(), DIGEST, 22);
        service.approuver(v2.id(), DIGEST, ENCADRANT);

        var relues = service.lister();
        assertEquals(2, relues.size());
        var r1 = relues.get(0);
        var r2 = relues.get(1);
        assertEquals(SHA_V1, r1.revision());
        assertEquals(Statut.TO_FIX, r1.statut());
        assertEquals(21, r1.buildNumber());
        assertNull(r1.digestAtteste());
        assertEquals(SHA_V2, r2.revision());
        assertEquals(Statut.DEPLOYING, r2.statut());
        assertEquals(22, r2.buildNumber());
        assertEquals(DIGEST, r2.digestAtteste());
        assertEquals(DIGEST, r2.digestApprouve());
        assertEquals(EQUIPE, r2.soumisePar());
        assertEquals("V2", depot.trouverParDigestApprouve(DIGEST).orElseThrow().version());
    }

    @Test
    @DisplayName("Parcours complet relu depuis PostgreSQL, avec l'acteur de chaque événement")
    void parcoursCompletEtActeurs() {
        var commit = Instant.parse("2026-12-15T08:47:00Z");
        var v2 = service.soumettre(PROJET, "V2", SHA_V2, commit, EQUIPE);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.attesterImage(v2.id(), DIGEST, 22);
        service.approuver(v2.id(), DIGEST, ENCADRANT);
        service.terminerRecette(v2.id(), DIGEST, true);
        service.attribuerLabel(v2.id(), "Code 212 Ready", ENCADRANT);

        var relue = service.trouver(v2.id());
        assertEquals(Statut.READY, relue.statut());
        assertEquals("Code 212 Ready", relue.productLabel());
        assertEquals(DIGEST, relue.digestDeploye());
        var types = service.evenements().stream().map(e -> e.type() + "=" + e.acteur()).toList();
        assertEquals(List.of("COMMIT=null", "SOUMISSION=" + EQUIPE, "BUILD_OK=jenkins", "ATTESTATION=jenkins",
            "APPROBATION=" + ENCADRANT, "RECETTE_OK=jenkins", "LABEL=" + ENCADRANT), types);
        assertEquals(commit, service.evenements().get(0).horodatage());
    }

    @Test
    @DisplayName("La contrainte d'unicité projet/révision est appliquée par PostgreSQL")
    void uniciteProjetRevision() {
        service.soumettre(PROJET, "V2", SHA_V2, null, EQUIPE);
        assertThrows(RevisionDejaSoumiseException.class, () -> service.soumettre(PROJET, "V2-bis", SHA_V2, null, EQUIPE));
        assertThrows(RevisionDejaSoumiseException.class, () -> depot.creer(PROJET, "V9", SHA_V2, Instant.now(), EQUIPE));
        assertThrows(VersionDejaSoumiseException.class, () -> service.soumettre(PROJET, "V2", SHA_V1, null, EQUIPE));
        // Un autre projet peut soumettre le même commit
        service.soumettre("autre-projet", "V1", SHA_V2, null, EQUIPE);
        assertEquals(2, service.lister().size());
    }

    @Test
    @DisplayName("Un digest n'est autorisé qu'une fois, même en écrivant directement dans le dépôt")
    void digestUniqueEnBase() {
        var v1 = service.soumettre(PROJET, "V1", SHA_V1, null, EQUIPE);
        service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, true));
        service.attesterImage(v1.id(), DIGEST, 21);
        service.approuver(v1.id(), DIGEST, ENCADRANT);
        var v2 = service.soumettre(PROJET, "V2", SHA_V2, null, EQUIPE);
        var copie = new Soumission(v2.id(), PROJET, "V2", SHA_V2, v2.soumiseLe(), EQUIPE, Statut.DEPLOYING,
            22, true, DIGEST, DIGEST, null, null);
        assertThrows(TransitionRefuseeException.class, () -> depot.mettreAJour(copie));
        assertEquals(Statut.VERIFYING, service.trouver(v2.id()).statut());
    }

    @Test
    @DisplayName("Un build associé à un autre SHA est rejeté et rien n'est écrit")
    void rejetBuildAutreSha() {
        var v2 = service.soumettre(PROJET, "V2", SHA_V2, null, EQUIPE);
        assertThrows(IllegalArgumentException.class,
            () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V1, 22, true)));
        var relue = service.trouver(v2.id());
        assertEquals(Statut.VERIFYING, relue.statut());
        assertNull(relue.buildNumber());
    }

    @Test
    @DisplayName("La répétition du même résultat ne crée ni doublon ni nouvel événement")
    void repetitionDuMemeResultat() {
        var v2 = service.soumettre(PROJET, "V2", SHA_V2, null, EQUIPE);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertEquals(Statut.VERIFIED, service.trouver(v2.id()).statut());
        assertEquals(2, service.evenements().size());
        assertTrue(service.evenements().stream().allMatch(e -> e.revision().equals(SHA_V2)));
    }
}
