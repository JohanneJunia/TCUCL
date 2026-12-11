-- Journal séparé : ni le classeur ni les résultats historiques d'origine ne sont modifiés.
ALTER TABLE bilan_historique
    ADD COLUMN reconciliations_scopes jsonb NOT NULL DEFAULT '[]'::jsonb,
    ADD CONSTRAINT ck_reconciliations_scopes_tableau CHECK (jsonb_typeof(reconciliations_scopes) = 'array');
