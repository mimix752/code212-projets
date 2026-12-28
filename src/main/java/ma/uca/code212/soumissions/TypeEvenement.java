package ma.uca.code212.soumissions;

/** Événements horodatés utilisés pour la traçabilité et les mesures du chantier 06. */
public enum TypeEvenement {
    COMMIT, SOUMISSION, BUILD_ECHEC, BUILD_OK,
    /** Jenkins a construit l'image de ce build, contrôlé son digest et produit sa provenance. */
    ATTESTATION,
    APPROBATION, RECETTE_OK, RECETTE_ECHEC, LABEL
}
