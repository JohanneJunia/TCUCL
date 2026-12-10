ALTER TABLE bilan_historique ADD COLUMN source_synthese varchar(12) NOT NULL DEFAULT 'ARCHIVE'
    CHECK (source_synthese IN ('ARCHIVE', 'RECALCUL'));
ALTER TABLE dechet ALTER COLUMN quantite_tonne TYPE real USING quantite_tonne::real;
ALTER TABLE bilan_historique ADD COLUMN journal_lignes jsonb CHECK (journal_lignes IS NULL OR jsonb_typeof(journal_lignes)='array');
