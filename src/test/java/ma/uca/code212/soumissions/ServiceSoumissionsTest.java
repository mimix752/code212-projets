package ma.uca.code212.soumissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ServiceSoumissionsTest {
    static final String SHA_V1 = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    static final String SHA_V2 = "2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c";
    static final String SHA_V3 = "3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d";
    static final String DIGEST_V2 = "sha256:" + "a".repeat(64);
    static final String DIGEST_AUTRE = "sha256:" + "b".repeat(64);

    private ServiceSoumissions service;

    @BeforeEach
    void preparer() {
        service = new ServiceSoumissions(new DepotEnMemoire(),
            Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Parcours complet : V1 TO_FIX, V2 READY avec label, V3 DEPLOY_FAILED")
    void parcoursCompletV1V2V3() {
        var v1 = service.soumettre("code212-projets", "V1", SHA_V1);
        assertEquals(Statut.VERIFYING, v1.statut());
        assertEquals(Statut.TO_FIX, service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false)).statut());

        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        assertEquals(Statut.VERIFIED, service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true)).statut());
        assertEquals(Statut.DEPLOYING, service.approuver(v2.id(), DIGEST_V2).statut());
        assertEquals(Statut.READY, service.terminerRecette(v2.id(), DIGEST_V2, true).statut());
        var labellisee = service.attribuerLabel(v2.id(), "Code 212 Ready");
        assertEquals("Code 212 Ready", labellisee.productLabel());
        assertEquals(SHA_V2, labellisee.revision());
        assertEquals(DIGEST_V2, labellisee.digestApprouve());

        var v3 = service.soumettre("code212-projets", "V3", SHA_V3);
        service.enregistrerBuild(v3.id(), new ResultatBuild(SHA_V3, 23, true));
        service.approuver(v3.id(), "sha256:" + "c".repeat(64));
        assertEquals(Statut.DEPLOY_FAILED, service.terminerRecette(v3.id(), DIGEST_AUTRE, true).statut());
    }

    @Test
    @DisplayName("Un résultat de build associé à un autre SHA est refusé")
    void refuseBuildDunAutreCommit() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        var e = assertThrows(IllegalArgumentException.class,
            () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V1, 22, true)));
        assertTrue(e.getMessage().contains("non à la révision soumise"));
        assertEquals(Statut.VERIFYING, service.trouver(v2.id()).statut());
    }

    @Test
    @DisplayName("La répétition du même résultat est idempotente")
    void repetitionDuMemeResultat() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        var premier = service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        var second = service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertSame(premier, second);
        assertEquals(2, service.evenements().size(), "SOUMISSION + un seul BUILD_OK");
    }

    @Test
    @DisplayName("Un résultat contradictoire pour la même version est refusé")
    void resultatContradictoire() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertThrows(IllegalStateException.class,
            () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, false)));
    }

    @Test
    @DisplayName("La même révision ne peut pas être soumise deux fois pour un projet")
    void uniciteProjetRevision() {
        service.soumettre("code212-projets", "V2", SHA_V2);
        assertThrows(RevisionDejaSoumiseException.class, () -> service.soumettre("code212-projets", "V2-bis", SHA_V2));
    }

    @Test
    @DisplayName("Le Product Label n'est attribué qu'à une version READY")
    void labelSeulementSiReady() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertThrows(IllegalStateException.class, () -> service.attribuerLabel(v2.id(), "Label"));
        service.approuver(v2.id(), DIGEST_V2);
        assertThrows(IllegalStateException.class, () -> service.attribuerLabel(v2.id(), "Label"));
        assertNull(service.trouver(v2.id()).productLabel());
    }

    @Test
    @DisplayName("Une version TO_FIX ne peut pas être approuvée")
    void approbationExigeVerified() {
        var v1 = service.soumettre("code212-projets", "V1", SHA_V1);
        service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false));
        assertThrows(IllegalStateException.class, () -> service.approuver(v1.id(), DIGEST_V2));
    }

    @Test
    @DisplayName("Un digest mal formé ou une révision invalide sont refusés")
    void validationDesFormats() {
        assertThrows(IllegalArgumentException.class, () -> service.soumettre("p", "V1", "PAS-UN-SHA"));
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertThrows(IllegalArgumentException.class, () -> service.approuver(v2.id(), "latest"));
    }

    @Test
    @DisplayName("Recette en échec si le service n'est pas en bonne santé")
    void recetteEchecSante() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        service.approuver(v2.id(), DIGEST_V2);
        assertEquals(Statut.DEPLOY_FAILED, service.terminerRecette(v2.id(), DIGEST_V2, false).statut());
    }

    @Test
    @DisplayName("L'heure du commit est tracée pour la mesure du délai")
    void heureDuCommitTracee() {
        var commit = Instant.parse("2026-12-15T08:47:00Z");
        service.soumettre("code212-projets", "V2", SHA_V2, commit);
        var premier = service.evenements().get(0);
        assertEquals(TypeEvenement.COMMIT, premier.type());
        assertEquals(commit, premier.horodatage());
    }

    @Test
    @DisplayName("Jenkins retrouve la soumission par son SHA, pas par un identifiant interne")
    void trouverParRevision() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        assertEquals(v2.id(), service.trouverParRevision("code212-projets", SHA_V2).id());
        assertThrows(java.util.NoSuchElementException.class,
            () -> service.trouverParRevision("code212-projets", SHA_V3));
    }

    @Test
    @DisplayName("Seul un digest autorisé par l'encadrant passe la barrière de recette")
    void barriereDeRecetteParDigest() {
        var v2 = service.soumettre("code212-projets", "V2", SHA_V2);
        service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
        assertThrows(java.util.NoSuchElementException.class, () -> service.trouverParDigestApprouve(DIGEST_V2));
        service.approuver(v2.id(), DIGEST_V2);
        assertEquals("V2", service.trouverParDigestApprouve(DIGEST_V2).version());
        assertThrows(java.util.NoSuchElementException.class, () -> service.trouverParDigestApprouve(DIGEST_AUTRE));
    }
}
