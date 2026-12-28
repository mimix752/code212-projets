package ma.uca.code212.comptes;

import java.time.Instant;

/**
 * Un compte. L'empreinte du mot de passe est nulle pour un compte créé par Google.
 *
 * @param email adresse en minuscules, unique
 */
public record Utilisateur(long id, String email, String nom, Role role, String empreinteMotDePasse, Instant creeLe) {

    @Override
    public String toString() {
        // Jamais l'empreinte dans un journal
        return "Utilisateur[" + id + ", " + email + ", " + role + "]";
    }
}
