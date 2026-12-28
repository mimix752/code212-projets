-- Comptes : une équipe (@uca.ac.ma) ou un encadrant (@uca.ma), qui est aussi le validateur.
-- L'empreinte est nulle pour un compte créé avec Google. Le mot de passe n'est jamais stocké.
CREATE TABLE utilisateur (
    id                     BIGSERIAL PRIMARY KEY,
    email                  VARCHAR(254) NOT NULL,
    nom                    VARCHAR(120) NOT NULL,
    role                   VARCHAR(20)  NOT NULL,
    empreinte_mot_de_passe VARCHAR(200),
    cree_le                TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_utilisateur_email UNIQUE (email),
    CONSTRAINT ck_utilisateur_role CHECK (role IN ('EQUIPE', 'ENCADRANT'))
);
