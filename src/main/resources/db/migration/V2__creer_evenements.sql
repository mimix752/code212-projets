-- Journal des transitions : la base des mesures de délai et de fréquence (chantier 06).
CREATE TABLE evenement (
    id            BIGSERIAL PRIMARY KEY,
    horodatage    TIMESTAMPTZ  NOT NULL,
    soumission_id BIGINT       NOT NULL REFERENCES soumission (id),
    projet        VARCHAR(120) NOT NULL,
    version       VARCHAR(40)  NOT NULL,
    revision      VARCHAR(40)  NOT NULL,
    type          VARCHAR(20)  NOT NULL,
    build         INTEGER,
    digest        VARCHAR(80),
    detail        VARCHAR(255)
);
CREATE INDEX ix_evenement_revision ON evenement (revision);
