-- Version 0 : seul jeu de facteurs disponible avant l'historisation.
ALTER TABLE facteurs_emission ADD COLUMN annee_validite integer NOT NULL DEFAULT 0;
CREATE INDEX facteurs_par_annee ON facteurs_emission(annee_validite, categorie, type, unite);

CREATE UNIQUE INDEX facteurs_version_unique ON facteurs_emission(annee_validite, categorie, type, unite)
    WHERE annee_validite > 0;

CREATE TABLE categorie_dechet (
    code varchar(255) PRIMARY KEY,
    categorie varchar(255) NOT NULL,
    traitement varchar(255) NOT NULL,
    UNIQUE(categorie, traitement)
);
INSERT INTO categorie_dechet VALUES
 ('BIO_COMPOST', 'Biodéchets', 'Compostage'),
 ('DANG_INCIN', 'Déchets dangereux', 'Incinération');

CREATE TABLE dechet_quantite (
    onglet_id bigint NOT NULL REFERENCES dechet_onglet(id) ON DELETE CASCADE,
    code varchar(255) NOT NULL REFERENCES categorie_dechet(code),
    tonnes double precision NOT NULL CHECK (tonnes >= 0),
    PRIMARY KEY (onglet_id, code)
);
