CREATE TABLE facteur_import_annuel (
    annee integer PRIMARY KEY CHECK (annee BETWEEN 1900 AND 9999),
    nom_fichier text NOT NULL,
    importe_le timestamp with time zone NOT NULL,
    empreinte varchar(64) NOT NULL,
    contenu bytea NOT NULL
);
