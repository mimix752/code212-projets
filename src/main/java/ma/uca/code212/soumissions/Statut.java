package ma.uca.code212.soumissions;

/** États d'une soumission, du dépôt de la version jusqu'au Product Label. */
public enum Statut {
    /** Version déposée, en attente du résultat Jenkins. */
    VERIFYING,
    /** Les contrôles Jenkins ont échoué : l'équipe doit corriger et soumettre une nouvelle version. */
    TO_FIX,
    /** Les contrôles Jenkins sont passés. */
    VERIFIED,
    /** L'encadrant a autorisé une image attestée : le déploiement en recette est en cours. */
    DEPLOYING,
    /** La recette a vérifié le digest et la santé du service. */
    READY,
    /** La recette a échoué (digest différent ou service en mauvaise santé). */
    DEPLOY_FAILED
}
