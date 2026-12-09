CREATE TABLE bilan_historique (
    entite_id bigint NOT NULL REFERENCES entite(id),
    annee integer NOT NULL,
    historique jsonb NOT NULL,
    classeur bytea NOT NULL,
    importe_le timestamptz NOT NULL DEFAULT current_timestamp,
    PRIMARY KEY (entite_id, annee)
);
