package ma.uca.code212.soumissions;

import java.util.List;
import java.util.Optional;

/** Stockage des soumissions et de leurs événements (mémoire ou PostgreSQL). */
public interface DepotSoumissions {

    /** Enregistre une nouvelle soumission ; l'unicité projet/révision est garantie par le dépôt. */
    Soumission creer(String projet, String version, String revision, java.time.Instant le);

    void mettreAJour(Soumission soumission);

    Optional<Soumission> trouver(long id);

    Optional<Soumission> trouverParRevision(String projet, String revision);

    List<Soumission> lister();

    void ajouterEvenement(Evenement evenement);

    List<Evenement> evenements();
}
