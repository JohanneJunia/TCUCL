# Import des bilans carbone historiques

Depuis le dashboard, l'administrateur sélectionne un classeur XLSX. Le superadministrateur choisit aussi l'établissement. L'aperçu affiche l'année, les effectifs, les émissions historiques, les erreurs Excel et les conflits avec les valeurs existantes.

La confirmation contrôle à nouveau le fichier, l'empreinte et les valeurs en base. Un classeur déjà importé pour le même établissement et la même année est refusé. Une année préinitialisée peut recevoir les champs compatibles, après choix explicite pour les conflits. Les champs actuellement pris en charge concernent les effectifs, certaines consommations d'énergie, la mobilité domicile-travail et certains achats. Les autres valeurs restent consultables dans l'historique. La synthèse historique exploite les résultats du classeur. Le recalcul complet des résultats historiques à partir de formulaires modifiés reste à développer.

## Recette

Le classeur JUNIA 2025 fournit 399 salariés, 4 112 étudiants et un total arrondi de 3 384,484 tCO₂e. Le test ImportHistoriquePostgresTest charge le classeur de référence depuis les ressources Maven, ou depuis le chemin facultatif TCUCL_TEST_BILAN_XLSX. La suite d'intégration utilise une base PostgreSQL de test et la recette de migration nécessite le droit CREATEDB sur le compte de test.

## Suppression d'un bilan et annulation d'un import

Le bouton **Supprimer** ouvre une confirmation qui identifie l'établissement et l'année.
Deux modes sont disponibles :

- Supprimer uniquement l'archive : fichier et synthèse historique supprimés ; les formulaires restent inchangés.
- Annuler l'import et supprimer l'archive : les anciennes valeurs des seuls champs effectivement modifiés par cet import sont restaurées, puis l'archive est supprimée. L'année et l'établissement ne sont jamais supprimés.

La migration V7 ajoute un journal des valeurs avant/après, des identifiants de lignes et une révision unique par archive. Les imports anciens ont un journal NULL : leur annulation automatique est volontairement interdite. Pour les nouveaux imports, la valeur après import correspond à la valeur réellement stockée en base (y compris les arrondis). L'annulation est transactionnelle : un écart entre la valeur actuelle et celle importée ou un changement de ligne métier bloque toute restauration. La révision empêche une confirmation périmée de supprimer un nouvel import. Une modification qui ramène exactement à la valeur importée reste indétectable par comparaison de valeurs. Aucun facteur d'émission n'est modifié par cette opération.

Après suppression, la synthèse n'utilise plus les résultats archivés ; elle s'appuie sur les données métier disponibles.
