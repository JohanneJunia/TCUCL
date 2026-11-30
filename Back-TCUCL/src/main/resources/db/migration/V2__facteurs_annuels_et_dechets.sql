-- Version 0 : seul jeu de facteurs disponible avant l'historisation.
ALTER TABLE facteurs_emission ADD COLUMN annee_validite integer NOT NULL DEFAULT 0;
CREATE INDEX facteurs_par_annee ON facteurs_emission(annee_validite, categorie, type, unite);

CREATE UNIQUE INDEX facteurs_version_unique ON facteurs_emission(annee_validite, categorie, type, unite)
    WHERE annee_validite > 0;
