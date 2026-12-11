ALTER TABLE bilan_historique DROP CONSTRAINT IF EXISTS bilan_historique_source_synthese_check;
ALTER TABLE bilan_historique ADD CONSTRAINT bilan_historique_source_synthese_check
    CHECK (source_synthese IN ('ARCHIVE','RECALCUL','RECONCILIE'));
ALTER TABLE bilan_historique ADD COLUMN reconciliation_bilan jsonb,
    ADD COLUMN journal_complements jsonb NOT NULL DEFAULT '[]'::jsonb
    CHECK (jsonb_typeof(journal_complements)='array');
