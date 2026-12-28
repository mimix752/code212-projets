package ma.uca.code212.comptes;

import java.util.Locale;
import java.util.Optional;

/**
 * Le rôle vient du domaine de l'adresse : @uca.ac.ma pour les équipes, @uca.ma pour les encadrants.
 * Le domaine doit correspondre exactement (pas de sous-domaine, pas d'autre domaine).
 */
public final class Domaines {
    private final String equipe;
    private final String encadrant;

    public Domaines(String equipe, String encadrant) {
        this.equipe = equipe.toLowerCase(Locale.ROOT);
        this.encadrant = encadrant.toLowerCase(Locale.ROOT);
    }

    public static Domaines parDefaut() {
        return new Domaines("uca.ac.ma", "uca.ma");
    }

    public String equipe() {
        return equipe;
    }

    public String encadrant() {
        return encadrant;
    }

    public Optional<Role> roleDe(String email) {
        if (email == null) {
            return Optional.empty();
        }
        int arobase = email.lastIndexOf('@');
        if (arobase <= 0 || arobase != email.indexOf('@')) {
            return Optional.empty();
        }
        String domaine = email.substring(arobase + 1).toLowerCase(Locale.ROOT);
        if (domaine.equals(equipe)) {
            return Optional.of(Role.EQUIPE);
        }
        if (domaine.equals(encadrant)) {
            return Optional.of(Role.ENCADRANT);
        }
        return Optional.empty();
    }
}
