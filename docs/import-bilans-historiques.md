# Import des bilans carbone historiques

Depuis le dashboard, l'administrateur sélectionne un classeur XLSX. Le superadministrateur choisit aussi l'établissement. L'aperçu affiche l'année, les effectifs, les émissions historiques, les erreurs Excel et les conflits avec les valeurs existantes.

La confirmation contrôle à nouveau le fichier, l'empreinte et les valeurs en base. Un classeur déjà importé pour le même établissement et la même année est refusé. Une année préinitialisée peut recevoir les champs compatibles, après choix explicite pour les conflits. Les champs actuellement pris en charge concernent les effectifs, certaines consommations d'énergie, la mobilité domicile-travail et certains achats. Les autres valeurs restent consultables dans l'historique. La synthèse historique exploite les résultats du classeur. Le recalcul complet des résultats historiques à partir de formulaires modifiés reste à développer.

## Recette

Le classeur JUNIA 2025 fournit 399 salariés, 4 112 étudiants et un total arrondi de 3 384,484 tCO₂e. Le test ImportHistoriquePostgresTest charge le classeur de référence depuis les ressources Maven, ou depuis le chemin facultatif TCUCL_TEST_BILAN_XLSX. La suite d'intégration utilise une base PostgreSQL de test et la recette de migration nécessite le droit CREATEDB sur le compte de test.
