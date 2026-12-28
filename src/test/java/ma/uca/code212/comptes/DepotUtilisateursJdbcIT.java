package ma.uca.code212.comptes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import ma.uca.code212.soumissions.DepotJdbc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Les comptes dans une vraie base PostgreSQL éphémère, avec toutes les migrations. */
@Testcontainers
class DepotUtilisateursJdbcIT {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private ServiceComptes comptes;

    @BeforeEach
    void preparer() throws Exception {
        try (var c = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             var st = c.createStatement()) {
            st.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public;");
        }
        new DepotJdbc(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()).migrer();
        comptes = new ServiceComptes(new DepotUtilisateursJdbc(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword()), Domaines.parDefaut(), Set.of("walid@uca.ma", "prof@uca.ma"));
    }

    @Test
    @DisplayName("Inscription, relecture et connexion persistées ; adresse unique en base")
    void persistance() {
        var u = comptes.inscrire("Équipe C", "equipe.c@uca.ac.ma", "motdepasse-solide");
        assertEquals(Role.EQUIPE, comptes.trouver(u.id()).orElseThrow().role());
        assertEquals(u.id(), comptes.connecter("equipe.c@uca.ac.ma", "motdepasse-solide").id());
        assertThrows(EmailDejaUtiliseException.class, () -> comptes.inscrire("Doublon", "equipe.c@uca.ac.ma", "motdepasse-solide"));
        var g = comptes.connecterGoogle(new ProfilGoogle("prof@uca.ma", "Pr. Prof", true));
        assertEquals(Role.ENCADRANT, g.role());
        assertTrue(comptes.trouver(g.id()).isPresent());
        var declare = comptes.inscrire("Walid", "walid@uca.ma", "motdepasse-solide");
        assertEquals(Role.ENCADRANT, comptes.connecter("walid@uca.ma", "motdepasse-solide").role());
        assertEquals(declare.id(), comptes.trouver(declare.id()).orElseThrow().id());
    }
}
