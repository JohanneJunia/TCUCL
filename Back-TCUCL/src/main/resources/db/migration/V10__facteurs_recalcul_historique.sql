-- Les facteurs récupérés sont spécifiques à l'établissement et à l'année du bilan importé.
ALTER TABLE bilan_historique ADD COLUMN facteurs_recalcul jsonb NOT NULL DEFAULT '[]'::jsonb,
 ADD CONSTRAINT ck_facteurs_recalcul_tableau CHECK (jsonb_typeof(facteurs_recalcul) = 'array');
