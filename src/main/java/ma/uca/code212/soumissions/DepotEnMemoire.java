package ma.uca.code212.soumissions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Dépôt en mémoire, utilisé par défaut quand aucune base PostgreSQL n'est configurée. */
public final class DepotEnMemoire implements DepotSoumissions {
    private final Map<Long, Soumission> soumissions = new LinkedHashMap<>();
    private final List<Evenement> evenements = new ArrayList<>();
    private long prochainId = 1;

    @Override
    public synchronized Soumission creer(String projet, String version, String revision, Instant le) {
        if (trouverParRevision(projet, revision).isPresent()) {
            throw new RevisionDejaSoumiseException(projet, revision);
        }
        var s = Soumission.nouvelle(prochainId++, projet, version, revision, le);
        soumissions.put(s.id(), s);
        return s;
    }

    @Override
    public synchronized void mettreAJour(Soumission soumission) {
        soumissions.put(soumission.id(), soumission);
    }

    @Override
    public synchronized Optional<Soumission> trouver(long id) {
        return Optional.ofNullable(soumissions.get(id));
    }

    @Override
    public synchronized Optional<Soumission> trouverParRevision(String projet, String revision) {
        return soumissions.values().stream()
            .filter(s -> s.projet().equals(projet) && s.revision().equals(revision))
            .findFirst();
    }

    @Override
    public synchronized List<Soumission> lister() {
        return soumissions.values().stream()
            .sorted(Comparator.comparingLong(Soumission::id))
            .toList();
    }

    @Override
    public synchronized void ajouterEvenement(Evenement evenement) {
        evenements.add(evenement);
    }

    @Override
    public synchronized List<Evenement> evenements() {
        return List.copyOf(evenements);
    }
}
