package ma.uca.code212.soumissions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Stockage des soumissions et de leurs événements (mémoire ou PostgreSQL). Le dépôt ne connaît
 * aucune règle du parcours : il garantit seulement l'unicité projet/révision.
 */
public interface DepotSoumissions {

    /**
     * Enregistre une nouvelle soumission à l'état VERIFYING.
     *
     * @throws RevisionDejaSoumiseException si ce projet a déjà soumis cette révision
     */
    Soumission creer(String projet, String version, String revision, Instant le, String par);

    void mettreAJour(Soumission soumission);

    Optional<Soumission> trouver(long id);

    Optional<Soumission> trouverParRevision(String projet, String revision);

    Optional<Soumission> trouverParVersion(String projet, String version);

    /** La soumission dont l'encadrant a autorisé ce digest, s'il y en a une. */
    Optional<Soumission> trouverParDigestApprouve(String digest);

    List<Soumission> lister();

    void ajouterEvenement(Evenement evenement);

    List<Evenement> evenements();
}
