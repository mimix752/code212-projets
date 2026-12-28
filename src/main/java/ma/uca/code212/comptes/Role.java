package ma.uca.code212.comptes;

/**
 * Les deux rôles de la plateforme. L'encadrant est aussi le validateur : il autorise les images
 * et attribue le Product Label. Jenkins n'a pas de compte : il s'identifie avec sa clé d'API.
 */
public enum Role {
    /** Étudiant d'une équipe (adresse @uca.ac.ma) : dépose des versions et suit leur parcours. */
    EQUIPE,
    /** Encadrant (adresse @uca.ma) : autorise les images et attribue le Product Label. */
    ENCADRANT
}
