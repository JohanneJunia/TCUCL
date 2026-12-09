-- NULL signifie import antérieur à la journalisation : aucune restauration automatique.
ALTER TABLE bilan_historique
    ADD COLUMN journal_import jsonb,
    ADD COLUMN revision uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD CONSTRAINT journal_import_historique_tableau
        CHECK (journal_import IS NULL OR jsonb_typeof(journal_import) = 'array');
