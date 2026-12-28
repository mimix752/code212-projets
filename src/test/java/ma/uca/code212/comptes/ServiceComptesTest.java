package ma.uca.code212.comptes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ServiceComptesTest {
    private final MutableClock horloge = new MutableClock(Instant.parse("2026-12-27T09:00:00Z"));
    private ServiceComptes comptes;

    @BeforeEach
    void preparer() {
        comptes = new ServiceComptes(new DepotUtilisateursEnMemoire(), Domaines.parDefaut(),
            Set.of("alaoui@uca.ma", " Walid@UCA.ma "), horloge);
    }

    @Test
    @DisplayName("Le rôle vient du domaine : @uca.ac.ma équipe, @uca.ma encadrant")
    void roleSelonLeDomaine() {
        var etudiante = comptes.inscrire("Mariam Essaber", "M.Essaber@UCA.AC.MA", "motdepasse-solide");
        var encadrant = comptes.inscrire("Pr. Alaoui", "alaoui@uca.ma", "autre-mot-de-passe");
        assertEquals(Role.EQUIPE, etudiante.role());
        assertEquals("m.essaber@uca.ac.ma", etudiante.email());
        assertEquals(Role.ENCADRANT, encadrant.role());
    }

    @Test
    @DisplayName("Sans vérification d'adresse, seul un encadrant déclaré par le labo s'inscrit avec un mot de passe")
    void encadrantDeclare() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> comptes.inscrire("Imposteur", "imposteur@uca.ma", "motdepasse-solide"));
        assertTrue(e.getMessage().contains("pas déclarée"));
        assertEquals(Role.ENCADRANT, comptes.inscrire("Walid", "walid@uca.ma", "motdepasse-solide").role());
        assertTrue(comptes.inscriptionEncadrantOuverte());
        // Les équipes n'ont pas besoin d'être déclarées
        assertEquals(Role.EQUIPE, comptes.inscrire("Équipe B", "equipe.b@uca.ac.ma", "motdepasse-solide").role());
    }

    @Test
    @DisplayName("Sans liste déclarée : aucun encadrant par mot de passe, Google reste possible")
    void sansListeDeclaree() {
        var ouvert = new ServiceComptes(new DepotUtilisateursEnMemoire(), Domaines.parDefaut(), Set.of(), horloge);
        assertFalse(ouvert.inscriptionEncadrantOuverte());
        assertThrows(IllegalArgumentException.class, () -> ouvert.inscrire("Prof", "prof@uca.ma", "motdepasse-solide"));
        assertEquals(Role.ENCADRANT, ouvert.connecterGoogle(new ProfilGoogle("prof@uca.ma", "Prof", true)).role());
    }

    @Test
    @DisplayName("Avec une liste déclarée, Google n'ouvre pas non plus d'encadrant non déclaré")
    void googleEtListe() {
        assertThrows(IllegalArgumentException.class,
            () -> comptes.connecterGoogle(new ProfilGoogle("inconnu@uca.ma", "Inconnu", true)));
        assertEquals(Role.ENCADRANT, comptes.connecterGoogle(new ProfilGoogle("walid@uca.ma", "Walid", true)).role());
    }

    @Test
    @DisplayName("Une adresse hors UCA, ou un sous-domaine, est refusée")
    void domaineRefuse() {
        for (String email : new String[] {"x@gmail.com", "x@etu.uca.ac.ma", "x@uca.ma.evil.com", "x@fakeuca.ma", "pas-une-adresse"}) {
            var e = assertThrows(IllegalArgumentException.class, () -> comptes.inscrire("X", email, "motdepasse-solide"), email);
            assertFalse(e.getMessage().isBlank());
        }
    }

    @Test
    @DisplayName("Mot de passe de 8 caractères au moins, nom obligatoire")
    void validations() {
        assertThrows(IllegalArgumentException.class, () -> comptes.inscrire("X", "x@uca.ac.ma", "court"));
        assertThrows(IllegalArgumentException.class, () -> comptes.inscrire(" ", "x@uca.ac.ma", "motdepasse-solide"));
        assertThrows(IllegalArgumentException.class, () -> comptes.inscrire("X", null, "motdepasse-solide"));
    }

    @Test
    @DisplayName("Une même adresse ne peut pas s'inscrire deux fois")
    void emailUnique() {
        comptes.inscrire("A", "a@uca.ac.ma", "motdepasse-solide");
        assertThrows(EmailDejaUtiliseException.class, () -> comptes.inscrire("A bis", "A@uca.ac.ma", "motdepasse-solide"));
    }

    @Test
    @DisplayName("Le mot de passe n'est pas stocké en clair et la connexion le vérifie")
    void connexion() {
        var u = comptes.inscrire("A", "a@uca.ac.ma", "motdepasse-solide");
        assertNotEquals("motdepasse-solide", u.empreinteMotDePasse());
        assertTrue(u.empreinteMotDePasse().startsWith("pbkdf2$"));
        assertEquals(u.id(), comptes.connecter(" A@uca.ac.ma ", "motdepasse-solide").id());
        assertThrows(IdentifiantsInvalidesException.class, () -> comptes.connecter("a@uca.ac.ma", "mauvais-mot"));
        assertThrows(IdentifiantsInvalidesException.class, () -> comptes.connecter("inconnu@uca.ac.ma", "motdepasse-solide"));
    }

    @Test
    @DisplayName("Cinq échecs en dix minutes bloquent l'adresse, puis le blocage expire")
    void limiteDeTentatives() {
        comptes.inscrire("A", "a@uca.ac.ma", "motdepasse-solide");
        for (int i = 0; i < 5; i++) {
            assertThrows(IdentifiantsInvalidesException.class, () -> comptes.connecter("a@uca.ac.ma", "faux-mot-de-passe"));
        }
        assertThrows(TropDeTentativesException.class, () -> comptes.connecter("a@uca.ac.ma", "motdepasse-solide"));
        horloge.avancer(Duration.ofMinutes(11));
        assertEquals("a@uca.ac.ma", comptes.connecter("a@uca.ac.ma", "motdepasse-solide").email());
    }

    @Test
    @DisplayName("Google : crée le compte à la première connexion, puis rejoint le même compte")
    void google() {
        var u = comptes.connecterGoogle(new ProfilGoogle("Alaoui@uca.ma", "Pr. Alaoui", true));
        assertEquals(Role.ENCADRANT, u.role());
        assertNull(u.empreinteMotDePasse());
        assertEquals(u.id(), comptes.connecterGoogle(new ProfilGoogle("alaoui@uca.ma", "Autre nom", true)).id());
        // Un compte Google n'a pas de mot de passe : la connexion par mot de passe échoue
        assertThrows(IdentifiantsInvalidesException.class, () -> comptes.connecter("alaoui@uca.ma", "nimporte-quoi"));
    }

    @Test
    @DisplayName("Google : adresse non vérifiée ou hors UCA refusée ; un compte existant est rejoint")
    void googleRefus() {
        assertThrows(IllegalArgumentException.class, () -> comptes.connecterGoogle(new ProfilGoogle("a@uca.ac.ma", "A", false)));
        assertThrows(IllegalArgumentException.class, () -> comptes.connecterGoogle(new ProfilGoogle("a@gmail.com", "A", true)));
        var inscrit = comptes.inscrire("A", "a@uca.ac.ma", "motdepasse-solide");
        assertEquals(inscrit.id(), comptes.connecterGoogle(new ProfilGoogle("a@uca.ac.ma", null, true)).id());
    }

    /** Horloge réglable pour les tests de durée. */
    static final class MutableClock extends Clock {
        private Instant maintenant;

        MutableClock(Instant depart) {
            this.maintenant = depart;
        }

        void avancer(Duration d) {
            maintenant = maintenant.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return maintenant;
        }
    }
}
