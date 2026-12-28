package ma.uca.code212.soumissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Règles métier du parcours, indépendantes du stockage et du web. */
class ServiceSoumissionsTest {
    static final String PROJET = "code212-projets";
    static final String SHA_V1 = "1a2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b";
    static final String SHA_V2 = "2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c";
    static final String SHA_V3 = "3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d";
    static final String DIGEST_V2 = "sha256:" + "a".repeat(64);
    static final String DIGEST_V3 = "sha256:" + "c".repeat(64);
    static final String DIGEST_AUTRE = "sha256:" + "b".repeat(64);
    static final String EQUIPE = "equipe.a@uca.ac.ma";
    static final String ENCADRANT = "encadrant@uca.ma";
    static final Instant MAINTENANT = Instant.parse("2026-12-15T09:00:00Z");

    private ServiceSoumissions service;

    @BeforeEach
    void preparer() {
        service = new ServiceSoumissions(new DepotEnMemoire(), Clock.fixed(MAINTENANT, ZoneOffset.UTC));
    }

    private Soumission deposer(String version, String sha) {
        return service.soumettre(PROJET, version, sha, null, EQUIPE);
    }

    /** Une version vérifiée par Jenkins, dont l'image est attestée : prête pour l'encadrant. */
    private Soumission attestee(String version, String sha, int build, String digest) {
        var s = deposer(version, sha);
        service.enregistrerBuild(s.id(), new ResultatBuild(sha, build, true));
        return service.attesterImage(s.id(), digest, build);
    }

    @Test
    @DisplayName("Parcours complet : V1 TO_FIX, V2 READY avec label, V3 DEPLOY_FAILED")
    void parcoursCompletV1V2V3() {
        var v1 = deposer("V1", SHA_V1);
        assertEquals(Statut.VERIFYING, v1.statut());
        assertEquals(Statut.TO_FIX, service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false)).statut());

        var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
        assertEquals(Statut.VERIFIED, v2.statut());
        assertEquals(Statut.DEPLOYING, service.approuver(v2.id(), DIGEST_V2, ENCADRANT).statut());
        assertEquals(Statut.READY, service.terminerRecette(v2.id(), DIGEST_V2, true).statut());
        var labellisee = service.attribuerLabel(v2.id(), "Code 212 Ready", ENCADRANT);
        assertEquals("Code 212 Ready", labellisee.productLabel());
        assertEquals(SHA_V2, labellisee.revision());
        assertEquals(DIGEST_V2, labellisee.digestApprouve());
        assertEquals(DIGEST_V2, labellisee.digestDeploye());

        var v3 = attestee("V3", SHA_V3, 23, DIGEST_V3);
        service.approuver(v3.id(), DIGEST_V3, ENCADRANT);
        assertEquals(Statut.DEPLOY_FAILED, service.terminerRecette(v3.id(), DIGEST_AUTRE, true).statut());
    }

    @Test
    @DisplayName("Chaque transition garde son acteur : équipe, Jenkins ou encadrant")
    void acteursTraces() {
        var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
        service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
        service.terminerRecette(v2.id(), DIGEST_V2, true);
        service.attribuerLabel(v2.id(), "Code 212 Ready", ENCADRANT);

        assertEquals(EQUIPE, service.trouver(v2.id()).soumisePar());
        var acteurs = service.evenements().stream().map(e -> e.type() + "=" + e.acteur()).toList();
        assertEquals(List.of("SOUMISSION=" + EQUIPE, "BUILD_OK=jenkins", "ATTESTATION=jenkins",
            "APPROBATION=" + ENCADRANT, "RECETTE_OK=jenkins", "LABEL=" + ENCADRANT), acteurs);
        assertTrue(service.evenements().stream().allMatch(e -> e.revision().equals(SHA_V2)),
            "tous les événements de V2 portent le SHA de V2");
    }

    @Nested
    @DisplayName("Dépôt d'une version")
    class Depot {
        @Test
        @DisplayName("La même révision ne peut pas être soumise deux fois pour un projet")
        void uniciteProjetRevision() {
            deposer("V2", SHA_V2);
            assertThrows(RevisionDejaSoumiseException.class, () -> deposer("V2-bis", SHA_V2));
            // Un autre projet peut soumettre le même commit
            service.soumettre("autre-projet", "V1", SHA_V2, null, EQUIPE);
        }

        @Test
        @DisplayName("Un numéro de version n'est utilisé qu'une fois par projet : V1 et V2 restent distinctes")
        void uniciteProjetVersion() {
            deposer("V2", SHA_V2);
            assertThrows(VersionDejaSoumiseException.class, () -> deposer("V2", SHA_V3));
            assertEquals(1, service.lister().size());
        }

        @Test
        @DisplayName("Le SHA complet est exigé : c'est lui que Jenkins publie")
        void shaComplet() {
            assertThrows(IllegalArgumentException.class, () -> deposer("V1", "PAS-UN-SHA"));
            assertThrows(IllegalArgumentException.class, () -> deposer("V1", SHA_V1.substring(0, 7)));
            assertThrows(IllegalArgumentException.class, () -> deposer("V1", SHA_V1.toUpperCase()));
            assertThrows(IllegalArgumentException.class, () -> deposer("V1", null));
        }

        @Test
        @DisplayName("Projet et version au format attendu (utilisables dans une URL et en base)")
        void formatProjetEtVersion() {
            assertThrows(IllegalArgumentException.class, () -> service.soumettre("Mon Projet", "V1", SHA_V1, null, EQUIPE));
            assertThrows(IllegalArgumentException.class, () -> service.soumettre("p".repeat(121), "V1", SHA_V1, null, EQUIPE));
            assertThrows(IllegalArgumentException.class, () -> service.soumettre(PROJET, "V 1", SHA_V1, null, EQUIPE));
            assertThrows(IllegalArgumentException.class, () -> service.soumettre(PROJET, "V".repeat(41), SHA_V1, null, EQUIPE));
            assertThrows(IllegalArgumentException.class, () -> service.soumettre(PROJET, "V1", SHA_V1, null, " "));
            assertEquals("V1", service.soumettre("  " + PROJET + " ", " V1 ", SHA_V1, null, EQUIPE).version());
            assertTrue(service.evenements().stream().noneMatch(e -> e.version().isBlank()));
        }

        @Test
        @DisplayName("L'heure du commit est tracée pour la mesure du délai, jamais dans le futur")
        void heureDuCommit() {
            var commit = Instant.parse("2026-12-15T08:47:00Z");
            service.soumettre(PROJET, "V2", SHA_V2, commit, EQUIPE);
            var premier = service.evenements().get(0);
            assertEquals(TypeEvenement.COMMIT, premier.type());
            assertEquals(commit, premier.horodatage());
            assertThrows(IllegalArgumentException.class,
                () -> service.soumettre(PROJET, "V3", SHA_V3, MAINTENANT.plusSeconds(3600), EQUIPE));
        }
    }

    @Nested
    @DisplayName("Résultat de build publié par Jenkins")
    class Build {
        @Test
        @DisplayName("Un résultat de build associé à un autre SHA est refusé")
        void refuseBuildDunAutreCommit() {
            var v2 = deposer("V2", SHA_V2);
            var e = assertThrows(IllegalArgumentException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V1, 22, true)));
            assertTrue(e.getMessage().contains("non à la révision soumise"));
            assertEquals(Statut.VERIFYING, service.trouver(v2.id()).statut());
        }

        @Test
        @DisplayName("La répétition du même résultat est idempotente")
        void repetitionDuMemeResultat() {
            var v2 = deposer("V2", SHA_V2);
            var premier = service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
            var second = service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
            assertEquals(premier.statut(), second.statut());
            assertEquals(premier.buildNumber(), second.buildNumber());
            assertEquals(2, service.evenements().size(), "SOUMISSION + un seul BUILD_OK");
        }

        @Test
        @DisplayName("Un résultat contradictoire pour la même version est refusé")
        void resultatContradictoire() {
            var v2 = deposer("V2", SHA_V2);
            service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
            assertThrows(TransitionRefuseeException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, false)));
            assertThrows(TransitionRefuseeException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 23, true)));
            assertEquals(Statut.VERIFIED, service.trouver(v2.id()).statut());
        }

        @Test
        @DisplayName("Un numéro de build n'appartient qu'à une révision du projet")
        void buildDejaAssocie() {
            var v1 = deposer("V1", SHA_V1);
            service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false));
            var v2 = deposer("V2", SHA_V2);
            assertThrows(TransitionRefuseeException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 21, true)));
            assertEquals(Statut.VERIFYING, service.trouver(v2.id()).statut());
        }

        @Test
        @DisplayName("Numéro de build positif et commit obligatoires")
        void formatDuResultat() {
            var v2 = deposer("V2", SHA_V2);
            assertThrows(IllegalArgumentException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 0, true)));
            assertThrows(IllegalArgumentException.class,
                () -> service.enregistrerBuild(v2.id(), new ResultatBuild(null, 22, true)));
            assertThrows(NoSuchElementException.class,
                () -> service.enregistrerBuild(999, new ResultatBuild(SHA_V2, 22, true)));
        }
    }

    @Nested
    @DisplayName("Image attestée et autorisation de l'encadrant")
    class Autorisation {
        @Test
        @DisplayName("Seule l'image attestée par Jenkins peut être autorisée")
        void seuleImageAttestee() {
            var v2 = deposer("V2", SHA_V2);
            service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
            var sansImage = assertThrows(TransitionRefuseeException.class,
                () -> service.approuver(v2.id(), DIGEST_V2, ENCADRANT));
            assertTrue(sansImage.getMessage().contains("pas encore attesté"));

            service.attesterImage(v2.id(), DIGEST_V2, 22);
            var autre = assertThrows(TransitionRefuseeException.class,
                () -> service.approuver(v2.id(), DIGEST_AUTRE, ENCADRANT));
            assertTrue(autre.getMessage().contains("n'est pas celui de l'image attestée"));
            assertEquals(Statut.VERIFIED, service.trouver(v2.id()).statut());
            assertTrue(service.evenements().stream().noneMatch(e -> e.type() == TypeEvenement.APPROBATION),
                "une autorisation refusée n'écrit rien");

            assertEquals(Statut.DEPLOYING, service.approuver(v2.id(), DIGEST_V2, ENCADRANT).statut());
        }

        @Test
        @DisplayName("L'image attestée vient du build qui a vérifié la révision, et ne change plus")
        void attestationDuBuildValide() {
            var v2 = deposer("V2", SHA_V2);
            service.enregistrerBuild(v2.id(), new ResultatBuild(SHA_V2, 22, true));
            assertThrows(TransitionRefuseeException.class, () -> service.attesterImage(v2.id(), DIGEST_V2, 30));
            service.attesterImage(v2.id(), DIGEST_V2, 22);
            assertEquals(DIGEST_V2, service.attesterImage(v2.id(), DIGEST_V2, 22).digestAtteste(), "idempotent");
            assertThrows(TransitionRefuseeException.class, () -> service.attesterImage(v2.id(), DIGEST_AUTRE, 22));
            assertEquals(1, service.evenements().stream().filter(e -> e.type() == TypeEvenement.ATTESTATION).count());
        }

        @Test
        @DisplayName("Une version TO_FIX n'a ni image attestée ni autorisation")
        void toFixBloquee() {
            var v1 = deposer("V1", SHA_V1);
            service.enregistrerBuild(v1.id(), new ResultatBuild(SHA_V1, 21, false));
            assertThrows(TransitionRefuseeException.class, () -> service.attesterImage(v1.id(), DIGEST_V2, 21));
            assertThrows(TransitionRefuseeException.class, () -> service.approuver(v1.id(), DIGEST_V2, ENCADRANT));
        }

        @Test
        @DisplayName("Un digest n'est autorisé que pour une seule version")
        void digestAutoriseUneSeuleFois() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            var v3 = attestee("V3", SHA_V3, 23, DIGEST_V2);
            var e = assertThrows(TransitionRefuseeException.class, () -> service.approuver(v3.id(), DIGEST_V2, ENCADRANT));
            assertTrue(e.getMessage().contains("V2"));
        }

        @Test
        @DisplayName("Un digest mal formé est refusé")
        void digestMalForme() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            assertThrows(IllegalArgumentException.class, () -> service.approuver(v2.id(), "latest", ENCADRANT));
            assertThrows(IllegalArgumentException.class, () -> service.attesterImage(v2.id(), "sha256:abc", 22));
        }

        @Test
        @DisplayName("Seul un digest autorisé par l'encadrant passe la barrière de recette")
        void barriereDeRecette() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            assertThrows(NoSuchElementException.class, () -> service.trouverParDigestApprouve(DIGEST_V2));
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            assertEquals("V2", service.trouverParDigestApprouve(DIGEST_V2).version());
            assertThrows(NoSuchElementException.class, () -> service.trouverParDigestApprouve(DIGEST_AUTRE));
        }
    }

    @Nested
    @DisplayName("Recette et Product Label")
    class RecetteEtLabel {
        @Test
        @DisplayName("Recette en échec si le service n'est pas en bonne santé ou si le digest diffère")
        void recetteEchec() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            assertEquals(Statut.DEPLOY_FAILED, service.terminerRecette(v2.id(), DIGEST_V2, false).statut());
            var v3 = attestee("V3", SHA_V3, 23, DIGEST_V3);
            service.approuver(v3.id(), DIGEST_V3, ENCADRANT);
            assertEquals(Statut.DEPLOY_FAILED, service.terminerRecette(v3.id(), "inconnu", true).statut());
            var dernier = service.evenements().get(service.evenements().size() - 1);
            assertEquals("Digest déployé différent du digest approuvé", dernier.detail());
        }

        @Test
        @DisplayName("La recette n'a lieu qu'après l'autorisation, une seule fois")
        void recetteApresAutorisation() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            assertThrows(TransitionRefuseeException.class, () -> service.terminerRecette(v2.id(), DIGEST_V2, true));
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            service.terminerRecette(v2.id(), DIGEST_V2, true);
            assertThrows(TransitionRefuseeException.class, () -> service.terminerRecette(v2.id(), DIGEST_V2, true));
            assertThrows(IllegalArgumentException.class, () -> service.terminerRecette(v2.id(), " ", true));
        }

        @Test
        @DisplayName("Le Product Label n'est attribué qu'à une version READY")
        void labelSeulementSiReady() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            assertThrows(TransitionRefuseeException.class, () -> service.attribuerLabel(v2.id(), "Label", ENCADRANT));
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            assertThrows(TransitionRefuseeException.class, () -> service.attribuerLabel(v2.id(), "Label", ENCADRANT));
            service.terminerRecette(v2.id(), DIGEST_V2, false);
            assertThrows(TransitionRefuseeException.class, () -> service.attribuerLabel(v2.id(), "Label", ENCADRANT));
            assertNull(service.trouver(v2.id()).productLabel());
        }

        @Test
        @DisplayName("Un seul Product Label, lié au commit et au digest de la version")
        void labelUnique() {
            var v2 = attestee("V2", SHA_V2, 22, DIGEST_V2);
            service.approuver(v2.id(), DIGEST_V2, ENCADRANT);
            service.terminerRecette(v2.id(), DIGEST_V2, true);
            assertThrows(IllegalArgumentException.class, () -> service.attribuerLabel(v2.id(), "x".repeat(81), ENCADRANT));
            assertThrows(IllegalArgumentException.class, () -> service.attribuerLabel(v2.id(), "Code\n212", ENCADRANT));
            service.attribuerLabel(v2.id(), "  Code 212 Ready  ", ENCADRANT);
            assertThrows(TransitionRefuseeException.class, () -> service.attribuerLabel(v2.id(), "Autre", ENCADRANT));
            var label = service.evenements().get(service.evenements().size() - 1);
            assertEquals(TypeEvenement.LABEL, label.type());
            assertEquals(SHA_V2, label.revision());
            assertEquals(DIGEST_V2, label.digest());
            assertEquals("Code 212 Ready", service.trouver(v2.id()).productLabel());
        }
    }

    @Test
    @DisplayName("Jenkins retrouve la soumission par son SHA, pas par un identifiant interne")
    void trouverParRevision() {
        var v2 = deposer("V2", SHA_V2);
        assertEquals(v2.id(), service.trouverParRevision(PROJET, SHA_V2).id());
        assertThrows(NoSuchElementException.class, () -> service.trouverParRevision(PROJET, SHA_V3));
    }
}
