package ma.uca.code212.comptes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Comptes en mémoire : perdus au redémarrage, comme les soumissions du mode mémoire. */
public final class DepotUtilisateursEnMemoire implements DepotUtilisateurs {
    private final Map<Long, Utilisateur> parId = new LinkedHashMap<>();
    private long prochainId = 1;

    @Override
    public synchronized Utilisateur creer(String email, String nom, Role role, String empreinte, Instant le) {
        if (trouverParEmail(email).isPresent()) {
            throw new EmailDejaUtiliseException(email);
        }
        var u = new Utilisateur(prochainId++, email, nom, role, empreinte, le);
        parId.put(u.id(), u);
        return u;
    }

    @Override
    public synchronized Optional<Utilisateur> trouverParEmail(String email) {
        return parId.values().stream().filter(u -> u.email().equals(email)).findFirst();
    }

    @Override
    public synchronized Optional<Utilisateur> trouver(long id) {
        return Optional.ofNullable(parId.get(id));
    }
}
