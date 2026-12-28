package ma.uca.code212.soumissions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Dépôt en mémoire, utilisé quand aucune base PostgreSQL n'est configurée (et par les tests). */
public final class DepotEnMemoire implements DepotSoumissions {
    private final Map<Long, Soumission> soumissions = new LinkedHashMap<>();
    private final List<Evenement> evenements = new ArrayList<>();
    private long prochainId = 1;

    @Override
    public synchronized Soumission creer(String projet, String version, String revision, Instant le, String par) {
        if (trouverParRevision(projet, revision).isPresent()) {
            throw new RevisionDejaSoumiseException(projet, revision);
        }
        var s = Soumission.nouvelle(prochainId++, projet, version, revision, le, par);
        soumissions.put(s.id(), s);
        return s;
    }

    @Override
    public synchronized void mettreAJour(Soumission soumission) {
        soumissions.replace(soumission.id(), soumission);
    }

    @Override
    public synchronized Optional<Soumission> trouver(long id) {
        return Optional.ofNullable(soumissions.get(id));
    }

    @Override
    public synchronized Optional<Soumission> trouverParRevision(String projet, String revision) {
        return premiere(s -> s.projet().equals(projet) && s.revision().equals(revision));
    }

    @Override
    public synchronized Optional<Soumission> trouverParVersion(String projet, String version) {
        return premiere(s -> s.projet().equals(projet) && s.version().equals(version));
    }

    @Override
    public synchronized Optional<Soumission> trouverParDigestApprouve(String digest) {
        return premiere(s -> digest.equals(s.digestApprouve()));
    }

    @Override
    public synchronized List<Soumission> lister() {
        return List.copyOf(soumissions.values());
    }

    @Override
    public synchronized void ajouterEvenement(Evenement evenement) {
        evenements.add(evenement);
    }

    @Override
    public synchronized List<Evenement> evenements() {
        return List.copyOf(evenements);
    }

    private Optional<Soumission> premiere(Predicate<Soumission> critere) {
        return soumissions.values().stream().filter(critere).findFirst();
    }
}
