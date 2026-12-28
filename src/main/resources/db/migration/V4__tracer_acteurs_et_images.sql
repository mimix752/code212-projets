-- Traçabilité des rôles : qui a déposé la version, quelle image Jenkins a attestée, et l'acteur
-- de chaque événement (adresse de l'équipe ou de l'encadrant, ou « jenkins »).
-- Colonnes facultatives : les lignes créées avant cette migration restent valides.
ALTER TABLE soumission ADD COLUMN soumise_par    VARCHAR(254);
ALTER TABLE soumission ADD COLUMN digest_atteste VARCHAR(80);
ALTER TABLE evenement  ADD COLUMN acteur         VARCHAR(254);

-- Un digest n'est autorisé que pour une seule version
CREATE UNIQUE INDEX uq_soumission_digest_approuve ON soumission (digest_approuve) WHERE digest_approuve IS NOT NULL;
CREATE INDEX ix_evenement_soumission ON evenement (soumission_id);
