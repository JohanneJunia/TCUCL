# TCUCL — Lot 5 : recette et audit final

## Périmètre / preuves

Référentiel : audit technique YES4014, v1.0 du 12/10/2026, pages 7–9 (50 tickets) et 24–26 (13 anomalies supplémentaires). Les numéros sont ceux du registre d'anomalies, **pas** les identifiants Ixx des scénarios de test. Le classeur disponible est le bilan JUNIA 2025, pas un registre de tickets supplémentaire. Les corrections sont évaluées sur la copie du code après lots 1–4 et les modifications du lot 5.

Légende :
- **TESTÉ** : test Java exécuté sur le comportement central (ne prouve pas l'interface).
- **CODE** : correctif repéré dans le code ; validation navigateur ou métier encore requise.
- **PARTIEL** : correction incomplète, ou preuve insuffisante ; ne pas clôturer le ticket global.
- **OUVERT** : fonctionnalité absente ou non résolue dans ce périmètre.

**Bilan du registre : 28 TESTÉ, 19 CODE, 13 PARTIEL, 3 OUVERT (63 entrées).**

## Registre de recette (50 tickets)

| Ticket | Sujet | Statut | Preuve / restant à vérifier |
|---|---|---|---|
| 1 | CO₂ bâtiment dans total | TESTÉ | BatimentImmobilisationMobilierOngletServiceImplTest : ancien, NA, ACV et total. |
| 2 | Synthèse EGES robuste | TESTÉ | SyntheseEGESRegressionTest : poste invalide, total non contaminé, diagnostics. |
| 3 | Totaux/ unités par onglet | PARTIEL | Achats et numérique en tCO₂e ; vérifier les 13 écrans et arrondis. |
| 4 | Saisie cloud | TESTÉ | ValidationMetierLot2Test et mapping numérique ; vérifier choix radio au rechargement. |
| 5 | Dashboard | PARTIEL | Synthèse API fiabilisée ; graphiques et affichage Angular à exécuter. |
| 6 | Icônes de validation | TESTÉ | MiseAJourEnergieTest, AnneesMetierTest ; lot 5 corrige clé Général dans TS et HTML. UI à vérifier. |
| 7 | Réinitialisation | TESTÉ | AnneesEtComptesPostgresTest.i28 + ReinitialisationMotDePasseTest ; livraison SMTP réelle non testée. |
| 8 | Navigation / doublon outlet | CODE | Lot 5 supprime second router-outlet et le faux bouton d'en-tête. |
| 9 | Accueil / retour | CODE | Boutons présents dans header et pages ; parcourir les 13 routes. |
| 10 | Année et concurrence chargements | PARTIEL | Lot 5 annule les requêtes obsolètes du header ; dashboard charge encore plusieurs flux. |
| 11 | Année universitaire dans header | CODE | Lot 5 AnneeService.getCurrentAcademicYear(), navigation au changement. Recette de septembre et changement rapide à faire. |
| 12 | Reprise des machines | TESTÉ | ParcoursPostgresTest.i09, AnneesEtComptesPostgresTest.i12 (rattrapage) ; ne pas assimiler à copie arbitraire d'une année déjà saisie. |
| 13 | Résultats trop détaillés | CODE | Achats : sous-totaux et details ; domicile-travail : lignes salarié/étudiant distinctes. |
| 14 | Largeur champs mobilité | CODE | Contrôle CSS/écran responsive nécessaire. |
| 15 | Rafraîchissement bâtiment | PARTIEL | Calcul testé ; ajout/suppression et modification interactive à vérifier. |
| 16 | Lisibilité saisie | PARTIEL | Suppression doublons ; harmonisation globale et essais utilisateur à faire. |
| 17 | Import mobilité internationale | TESTÉ | ImportMobiliteMvcTest, ParcoursPostgresTest.i05–i07 : import, remplacement, rollback. |
| 18 | Mise en page résultats commune | PARTIEL | Présentation améliorée par onglet, pas de composant unique couvrant les 13 onglets. |
| 19 | Boutons de sauvegarde factices | CODE | Lot 5 supprime les deux boutons avec temporisation ; saisies restent envoyées par leurs événements ; erreurs et relecture à tester. |
| 20 | Libellés tonnes | CODE | Recherche HTML : tCO₂e uniformisé pour libellés ciblés (dont historique). Vérifier exports et titres dynamiques séparément. |
| 21 | Visibilité du mot de passe | CODE | Login et formulaires de mot de passe ; recette DOM non exécutée. |
| 25 | Libellés déchets | CODE | getTypeLabel() et catégories dynamiques. |
| 26 | Décimales Énergie | CODE | EnergieSaisieDonneesPageComponent.parseNumber et formatage ; test de saisie 12,5 MWh en navigateur à exécuter. |
| 28 | Trajectoire réservée au superadmin | TESTÉ | ParcoursPostgresTest.i26 et TrajectoireEtSuiviPostgresTest ; contrôles API. |
| 29 | Origine des données 2019 | CODE | Lot 5 retire valeurs indicatives codées en dur ; seuls indicateurs disponibles sont renseignés. |
| 30 | Accès outil de suivi | TESTÉ | ParcoursPostgresTest.i26 et recette HTTP multi-entités. |
| 31 | Moyenne / première année | CODE | Explication dans title de l'outil de suivi ; valider compréhension utilisateur. |
| 32 | Taux de fuite R410a | TESTÉ | EmissionFugitiveRecetteTest : 20 % connu et taux théorique 0,06 ; 4 et 1,2 tCO₂e avec facteur fictif de test. |
| 34 | Modèle Excel facteurs | PARTIEL | Import/validation et aperçu annuel existent ; modèle vierge téléchargeable dédié non retrouvé. |
| 35 | Source externe facteurs | OUVERT | Aucune intégration externe automatisée démontrée ; arbitrage de source/licence nécessaire. |
| 36 | Modèle Excel mobilité internationale | CODE | MobInternationalOngletController /modele-excel et contrôles à l'import ; téléchargement UI à vérifier. |
| 37 | Effacement d'une saisie | TESTÉ | EffacementPatchLot2Test, Phase2PostgresTest.ticket37, ImportsEtSaisiesPostgresTest.lot2_effacement. |
| 41 | SMTP / communication | PARTIEL | Configuration disponible ; fallback historique Gmail subsiste ; SMTP réel non exercé. |
| 42 | Facteurs versionnés par an | TESTÉ | Phase2PostgresTest.ticket42, ImportsEtSaisiesPostgresTest.i42 : isolation, conflit et droits. |
| 43 | Vue consolidée superadmin | TESTÉ | API SyntheseEGESServiceImpl, SyntheseEGESRegressionTest et refus non-superadmin HTTP ; UI à vérifier. |
| 45 | Catégories déchets extensibles | TESTÉ | Phase2PostgresTest.tickets45_62_63, DechetsReglesTest. |
| 46 | Documents associés | PARTIEL | Historique stocke le classeur et permet téléchargement ; pièces justificatives génériques par onglet non retrouvées. |
| 50 | Datacenter / réseau | PARTIEL | Mapping et validation de la méthode ; affichage unités corrigé, cas chiffré datacenter/réseaux en UI à vérifier. |
| 52 | Total dashboard | TESTÉ | SyntheseEGESRegressionTest, logique dashboard utilise valeur backend ; vérifier rendu. |
| 53 | Trottinette électrique | CODE | transport.enum.ts libellé explicite ; présence et saisie à vérifier. |
| 54 | Réglages trajectoire | TESTÉ | ReglagesTrajectoireTest et TrajectoireEtSuiviPostgresTest.i23-i25 ; validation des résultats client reste nécessaire. |
| 57 | Surface campus | PARTIEL | OutilSuivi expose surface par année ; rapprochement des bâtiments partagés/import incomplet reste nécessaire. |
| 58 | Année 2019 | TESTÉ | MigrationHistoriquePostgresTest, AnneesMetierTest, SyntheseEGESRegressionTest (0 usager), ObjectifsSuiviTest ; barre graphique non vérifiée. |
| 59 | Synthèses anciennes / nouvelles | PARTIEL | Ancienne route toujours accessible ; supprimer ou garder après arbitrage métier. |
| 60 | Pilotage par scénario | OUVERT | PilotageScenarioPageComponent : tableau en mémoire, aucune persistance ni simulation complète. |
| 61 | Bilan FUPL | PARTIEL | Consolidation multi-entités API existante ; périmètre organisationnel FUPL à valider avec client. |
| 62 | Biodéchets | TESTÉ | Phase2PostgresTest.tickets45_62_63. |
| 63 | Déchets dangereux | TESTÉ | Phase2PostgresTest.tickets45_62_63. |
| 64 | Export établissement | TESTÉ | ImportsEtSaisiesPostgresTest.i22, RecetteHttpSystemePostgresTest, export XLSX lisible. |
| 65 | Export FUPL | OUVERT | Endpoint export consolidé séparé non retrouvé ; ne pas confondre export établissement et consolidation écran. |

## Anomalies supplémentaires (13)

| ID | Sujet | Statut | Preuve / restant |
|---|---|---|---|
| S1 | Méthode restauration | TESTÉ | CalculsPostesEgesTest, ImportsEtSaisiesPostgresTest.i16, ImportHistoriqueComplexePostgresTest. |
| S2 | Pays non reconnus | CODE | Liste pays issue du backend (paysDisponibles), ancienne enum front divergente subsiste comme mapping. Tester alias et affichage. |
| S3 | Validation métier | TESTÉ | ValidationMetierLot2Test : ACV, mobilier, train, parking, fuite, numérique, immobilisations. |
| S4 | Gaz en tonnes | CODE | Liste unités Gaz limitée à MWh PCS et m³. |
| S5 | R407a | TESTÉ | EmissionFugitiveRecetteTest.s5_s9 : libellé R407a reconnu. |
| S6 | Parts modales | TESTÉ | PartsModalesDomicileTravailTest. |
| S7 | Admin de même entité | TESTÉ | PermissionsCompteTest + AnneesEtComptesPostgresTest.i27. |
| S8 | Facteur manquant sans alerte | TESTÉ | DiagnosticCalculEGESTest, ImportFacteursTest, export avertissements. |
| S9 | Comparaison des libellés fluide | TESTÉ | EmissionFugitiveRecetteTest.s5_s9 : chaînes distinctes par identité, même contenu et rejet inconnu. |
| S10 | Doublons mise à jour | CODE | Managers voyage, numérique et parking : pas de .add() sur mise à jour ; vérifier séquence PATCH répétée. |
| S11 | Données sensibles / diagnostics | TESTÉ | ErreursApiLot2Test, AnneesEtComptesPostgresTest.i29 et ImportsEtSaisiesPostgresTest.lot2_jetonInvalide ; pas d'audit de sécurité externe. |
| S12 | Routes non protégées | CODE | authGuard sur les routes ; 3 tests Angular réactivés et recette Playwright à lancer. |
| S13 | Session après F5 | CODE | AuthService restaure profil et token, rejet format/expiration ; tests Angular ajoutés, validation serveur de la signature reste nécessaire. |

## Recette import historique (lots 3–5)

Les tests ImportHistoriquePostgresTest, ImportHistoriqueRecalculPostgresTest, ImportHistoriqueComplexePostgresTest et RecetteHttpSystemePostgresTest vérifient l'archive, la création d'année, le transfert métier, les droits, la révision, la restauration et les conflits. Ne pas clôturer les questions client (mobilier sans date, câblage non modélisé, totaux historiques sans détails, arbitrage du remplacement d'un bilan existant).

## Exécuter les tests

Utiliser exclusivement une base PostgreSQL de tests, jamais la production. Les tests utilisent des comptes et entités temporaires ; les migrations et initialisations modifient cette base. Si le classeur embarqué n'existe pas, définir TCUCL_TEST_BILAN_XLSX vers le vrai fichier JUNIA 2025. Ne pas exporter de mot de passe dans l'historique du shell.

Depuis Back-TCUCL, avec les variables TCUCL_TEST_JDBC_URL, TCUCL_TEST_MIGRATION_JDBC_URL, TCUCL_TEST_DB_USER, TCUCL_TEST_DB_PASSWORD et SPRING_DATASOURCE_* habituelles :

```sh
bash ./mvnw clean test
bash ./mvnw -Pcoverage clean verify
```

Rapport JaCoCo opt-in : target/site/jacoco/index.html. Aucun pourcentage mesuré ici faute d'agent JaCoCo disponible. La première exécution Maven doit pouvoir télécharger le plugin.

Frontend, depuis Front-TCUCL/frontend :

```sh
npm ci
npm run build
npm test -- --watch=false --browsers=ChromeHeadless --code-coverage
```

Recette navigateur sur Docker local (application compilée, API locale, entité jetable et administrateur local dont le nom commence par « Recette E2E ») :

```sh
cd e2e
npm install
npx playwright install chromium
export TCUCL_E2E_FRONT=http://localhost:8081
export TCUCL_E2E_API=http://localhost:8080/api
export TCUCL_E2E_ENTITE='Recette E2E'
export TCUCL_E2E_EMAIL='adresse-du-compte-test'
export TCUCL_E2E_XLSX='/chemin/reel/vers/JUNIA-2025.xlsx'
read -rsp 'Mot de passe du compte de recette : ' TCUCL_E2E_PASSWORD; printf '\n'
export TCUCL_E2E_PASSWORD
TCUCL_E2E_ALLOW_WRITES=1 npm test
unset TCUCL_E2E_PASSWORD
```

Le script refuse les URL non locales et une entité qui possède déjà l'archive 2025. Il ne fabrique pas de comptes, teste la navigation, connexion, F5, import, téléchargement avec SHA-256, recalcul et annulation. En cas d'échec après import, l'état est laissé pour diagnostic : utiliser uniquement une entité jetable, ne jamais utiliser une vraie entité client.

## Résultat de cette session (10 décembre 2026)

- 135 tests backend lancés avec JUnit Platform, Java 21 ciblant Java 17 et PostgreSQL 17.7 : 135 réussis, 0 échec, 0 ignoré. Un test supplémentaire utilise un serveur HTTP embarqué sur port dynamique et deux tests unitaires ciblent les émissions fugitives ; les autres comprennent les tests unitaires et MockMvc/PostgreSQL précédents.
- Pas de compilation Angular ni d'exécution Karma/Playwright : dépendances Angular indisponibles en cache (npm ci --offline : ENOTCACHED). Syntaxe du script Playwright vérifiée via node --check.
- Application du patch à vérifier sur la branche effective avant PR. Pas de nouveau schéma, pas de changement Compose partagé.
- Go/no-go : backend validé sur la copie, validation navigateur et couverture à exécuter, tickets ouverts/partiels et décisions client à conserver dans le registre ; ne pas annoncer 63/63 clôturés.
