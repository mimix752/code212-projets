-- Chantier 01 : une ligne par version soumise. Le SHA, le statut, le build et le digest sont persistés.
CREATE TABLE soumission (
    id              BIGSERIAL PRIMARY KEY,
    projet          VARCHAR(120) NOT NULL,
    version         VARCHAR(40)  NOT NULL,
    revision        VARCHAR(40)  NOT NULL,
    soumise_le      TIMESTAMPTZ  NOT NULL,
    statut          VARCHAR(20)  NOT NULL,
    build_number    INTEGER,
    build_passed    BOOLEAN,
    digest_approuve VARCHAR(80),
    digest_deploye  VARCHAR(80),
    product_label   VARCHAR(120),
    -- Unicité projet/révision : un même commit ne peut être soumis qu'une fois par projet
    CONSTRAINT uq_soumission_projet_revision UNIQUE (projet, revision),
    CONSTRAINT ck_soumission_statut CHECK (statut IN
        ('VERIFYING', 'TO_FIX', 'VERIFIED', 'DEPLOYING', 'READY', 'DEPLOY_FAILED'))
);
