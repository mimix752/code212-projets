package ma.uca.code212.soumissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    static final String SHA_V1 = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    static final String SHA_V2 = "2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c";
    static final String DIGEST = "sha256:" + "d".repeat(64);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private ServiceSoumissions service;

    @BeforeEach
    void preparer() throws Exception {
        try (var c = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var st = c.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public;");
        }
        var depot = new DepotJdbc(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()).migrer();
        service = new ServiceSoumissions(depot);
    }

    @Test
    @DisplayName("SHA, statut, build et digest sont persistés ; V1 et V2 restent séparées")
    void persisteV1EtV2Separement() {
        var v1 = service.soumettre("code212-projets", "V1", SHA_V1);
        service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false));
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.approuver(v2.id(), DIGEST);

        var relues = service.lister();
        assertEquals(2, relues.size());
        var r1 = relues.get(0);
        var r2 = relues.get(1);
        assertEquals(SHA_V1, r1.revision());
        assertEquals(Statut.TO_FIX, r1.statut());
        assertEquals(21, r1.buildNumber());
        assertEquals(SHA_V2, r2.revision());
        assertEquals(Statut.DEPLOYING, r2.statut());
        assertEquals(22, r2.buildNumber());
        assertEquals(DIGEST, r2.digestApprouve());
    }

    @Test
    @DisplayName("La contrainte d'unicité projet/révision est appliquée par PostgreSQL")
    void uniciteProjetRevision() {
        service.soumettre("code212-projets", "V2", SHA_V2);
        assertThrows(RevisionDejaSoumiseException.class, () -> service.soumettre("code212-projets", "V2-bis", SHA_V2));
        // Un autre projet peut soumettre le même commit
        service.soumettre("autre-projet", "V1", SHA_V2);
        assertEquals(2, service.lister().size());
    }

    @Test
    @DisplayName("Un build associé à un autre SHA est rejeté et rien n'est écrit")
    void rejetBuildAutreSha() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        assertThrows(IllegalArgumentException.class,
            () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V1, 22, true)));
        var relue = service.trouver(v2.id());
        assertEquals(Statut.VERIFYING, relue.statut());
        assertEquals(null, relue.buildNumber());
    }

    @Test
    @DisplayName("La répétition du même résultat ne crée ni doublon ni nouvel événement")
    void repetitionDuMemeResultat() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertEquals(Statut.VERIFIED, service.trouver(v2.id()).statut());
        assertEquals(2, service.evenements().size());
        assertTrue(service.evenements().stream().allMatch(e -> e.revision().equals(SHA_V2)));
    }
}
