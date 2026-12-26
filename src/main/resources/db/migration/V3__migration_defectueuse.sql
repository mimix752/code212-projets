-- Chantier 01 · Migration VOLONTAIREMENT défectueuse (démonstration).
-- La copier dans src/main/resources/db/migration/, pousser : DepotJdbcIT échoue, la CI s'arrête
-- avant toute livraison. La retirer et relancer la même suite pour revenir au vert.
ALTER TABLE soumission ADD COLUMN environnement VARCHAR(30) NOT NULL DEFAUT 'recette';
