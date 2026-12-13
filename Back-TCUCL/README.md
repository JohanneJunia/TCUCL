# Back-TCUCL

API Spring Boot (Java 17) de la plateforme Trajectoire Carbone UCL. Le schéma de la base est géré
par Flyway (`src/main/resources/db/migration`) ; Hibernate se contente de le vérifier
(`ddl-auto=validate`).

## Lancer en local

Le back refuse de démarrer sans clé de signature des jetons, sauf avec le profil `dev`.

```bash
# soit le profil local (clé aléatoire, sessions perdues à chaque redémarrage)
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run

# soit une clé dans le .env à la racine du dépôt
APP_JWT_KEY=$(openssl rand -hex 32)
```

## Variables d'environnement

| Variable | Obligatoire | Rôle |
|---|---|---|
| `APP_JWT_KEY` | oui, hors profil `dev` | Clé de signature des jetons : au moins 32 caractères aléatoires, propre à chaque environnement, jamais publiée. La changer déconnecte tous les utilisateurs. |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | oui en production | Connexion PostgreSQL. |
| `APP_CONNEXION_MAX_ECHECS` | non (5) | Échecs de connexion tolérés par adresse e-mail avant blocage. |
| `APP_CONNEXION_MAX_ECHECS_PAR_IP` | non (100) | Même chose par adresse IP (seuil haut : un campus peut partager une IP). |
| `APP_CONNEXION_FENETRE_MINUTES` / `APP_CONNEXION_BLOCAGE_MINUTES` | non (15 / 15) | Fenêtre de comptage et durée du blocage. |

## Tests

Les tests d'intégration utilisent une base PostgreSQL dédiée, jamais celle de production :

```bash
TCUCL_TEST_JDBC_URL=jdbc:postgresql://localhost:5432/tcucl_test \
TCUCL_TEST_MIGRATION_JDBC_URL=jdbc:postgresql://localhost:5432/tcucl_test \
TCUCL_TEST_DB_USER=tcucl_test_user TCUCL_TEST_DB_PASSWORD=... \
./mvnw test
```

Les tests marqués JUNIA 2025 sont ignorés si le classeur `src/test/resources/bilans/junia-2025.xlsx`
n'est pas fourni (il contient des données réelles et n'est pas versionné). L'intégration continue
(`.github/workflows/ci.yml`) lance toute la suite à chaque pull request.

## Avant chaque déploiement

1. **Sauvegarder la base de production.**
2. **Vérifier que les migrations déjà appliquées n'ont pas été modifiées.** Au démarrage, Flyway compare
   la somme de contrôle de chaque migration appliquée avec le fichier du dépôt ; au moindre écart, le
   back refuse de démarrer (« Migration checksum mismatch »). Restaurer la sauvegarde dans une base de
   recette, puis y démarrer la nouvelle version :

   ```bash
   psql -d recette -c "select version, checksum, success from flyway_schema_history order by installed_rank;"
   SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/recette ./mvnw spring-boot:run
   ```

   Si une migration déjà appliquée a changé, ne pas la retoucher et ne pas lancer `flyway repair` en
   production sans décision explicite : remettre le fichier d'origine et créer une nouvelle migration
   `V<n+1>__...sql`.
3. **Définir `APP_JWT_KEY`** dans l'environnement de production si ce n'est pas déjà fait.
