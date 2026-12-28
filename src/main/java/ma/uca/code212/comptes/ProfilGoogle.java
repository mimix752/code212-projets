package ma.uca.code212.comptes;

/** Ce que Google renvoie de l'utilisateur après la connexion (point d'accès userinfo). */
public record ProfilGoogle(String email, String nom, boolean emailVerifie) {}
