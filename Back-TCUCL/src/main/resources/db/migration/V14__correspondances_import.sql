-- Correspondances de libellés validées par l'établissement à l'import d'un classeur historique :
-- « tel libellé de son classeur correspond à telle ligne du modèle ». Réutilisées aux imports suivants.
CREATE TABLE correspondance_import (
    entite_id bigint NOT NULL REFERENCES entite(id) ON DELETE CASCADE,
    onglet varchar(64) NOT NULL,
    adresse varchar(8) NOT NULL,
    libelle varchar(200) NOT NULL,
    auteur varchar(320),
    cree_le timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (entite_id, onglet, adresse, libelle),
    CONSTRAINT ck_correspondance_adresse CHECK (adresse ~ '^[A-Q][0-9]{1,4}$'),
    CONSTRAINT ck_correspondance_libelle CHECK (length(btrim(libelle)) > 0)
);
