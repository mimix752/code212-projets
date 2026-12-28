package ma.uca.code212.comptes;

import java.time.Instant;
import java.util.Optional;

/** Stockage des comptes : en mémoire pour la démonstration, PostgreSQL sinon. */
public interface DepotUtilisateurs {
    /** @throws EmailDejaUtiliseException si un compte existe déjà avec cette adresse */
    Utilisateur creer(String email, String nom, Role role, String empreinteMotDePasse, Instant le);

    Optional<Utilisateur> trouverParEmail(String email);

    Optional<Utilisateur> trouver(long id);
}
