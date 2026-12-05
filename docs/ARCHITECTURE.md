# Architecture technique — Astra-School

## Vue d'ensemble

Architecture monolithique modulaire, adaptée à un établissement unique et à une exploitation hors Internet sur réseau local.

```text
Postes du secrétariat / direction / enseignants
                 |
          Navigateur Web
                 |
        Réseau local (LAN)
                 |
        Serveur de l'établissement
          |             |
      Frontend       API REST
     React/Vite   Spring Boot
                        |
                  PostgreSQL
                        |
             Stockage local des fichiers
```

Le navigateur ne se connecte jamais directement à PostgreSQL. Toutes les opérations passent par l'API Spring Boot.

## Technologies de base

- Java 21 et Spring Boot 3.x.
- Spring Web, Validation, Spring Security, Spring Data JPA.
- PostgreSQL comme base relationnelle.
- Flyway pour versionner les migrations SQL.
- React, TypeScript, Vite, Tailwind CSS et Lucide React.
- API REST documentée ; DTO séparés des entités persistées.

Les versions exactes des dépendances seront figées et vérifiées lors de la génération du socle compilable.

## Organisation backend

```text
backend/src/main/java/ml/astraschool/
  AstraSchoolApplication.java
  config/
  controller/
  dto/
  entity/
  exception/
  repository/
  security/
  service/
```

Chaque domaine métier pourra ensuite être regroupé dans des sous-packages cohérents sans transformer l'application en microservices.

## Organisation frontend

```text
frontend/src/
  api/
  components/
  features/
  layouts/
  pages/
  routes/
  i18n/
  themes/
  types/
  utils/
```

Les appels HTTP sont centralisés. Les états loading/success/error/empty sont des comportements standards des composants et pages.

## Données et intégrité

- Clés étrangères, contraintes d'unicité et index sur les recherches fréquentes.
- Transactions pour les inscriptions, évaluations et opérations de caisse.
- Migrations Flyway versionnées.
- Historisation des changements sensibles.
- Suppression logique lorsque la conservation métier est nécessaire.
- Instantané des paramètres d'en-tête au moment de la finalisation d'un bulletin.

## Paramètres de l'établissement

Les informations institutionnelles sont enregistrées en base dans une configuration unique liée à l'établissement. Le logo est enregistré dans un répertoire local du serveur. Les documents finalisés stockent un instantané JSON des mentions et du logo utilisés, afin de préserver leur rendu historique.

## Règles financières

Les types de frais sont configurés par année scolaire. La règle initiale est :
- scolarité : seulement pour les élèves non réguliers ;
- tenue scolaire : tous les élèves ;
- masse de garantie : tous les élèves.

L'application des frais est réalisée côté service métier, jamais uniquement dans le formulaire React.

## Déploiement local

Un serveur dédié, un routeur/switch et un onduleur sont recommandés. Le frontend est servi localement ; aucune ressource essentielle ne doit être chargée depuis Internet. Les sauvegardes doivent être stockées sur un support distinct du disque principal et leur restauration doit être testée.

## Limite importante

« Hors ligne » signifie ici sans accès Internet, mais avec le serveur local et le réseau de l'établissement disponibles. La panne du serveur ou du LAN interrompt les opérations nécessitant la base centrale ; aucune synchronisation multi-postes différée n'est supposée dans cette architecture.


## Authentification et contrôle d'accès

- L'API utilise une authentification stateless : identifiant/mot de passe à la connexion, puis jeton d'accès JWT Bearer.
- Les mots de passe sont vérifiés avec BCrypt (facteur de coût 12). Les mots de passe en clair ne sont jamais stockés.
- Les jetons d'accès ont une durée courte (15 minutes par défaut, configurable) et leur signature est vérifiée à chaque requête.
- La clé de signature est obligatoire et doit être fournie par la variable d'environnement `JWT_SECRET` sous forme Base64, avec au moins 32 octets après décodage. Ne jamais la versionner dans Git.
- Les rôles et permissions associés au compte sont chargés depuis PostgreSQL et ajoutés aux autorités Spring Security. Les contrôles fins doivent être appliqués dans les contrôleurs/services avec `@PreAuthorize` et les codes de permission.
- Seule la route `POST /api/auth/login` est publique à ce stade ; les autres routes nécessitent un jeton valide.
- Aucun compte administrateur ni mot de passe par défaut n'est créé par migration SQL. Le mécanisme d'initialisation sécurisée du premier administrateur reste à réaliser avant le premier déploiement.

**État de réalisation :** la connexion et la validation des JWT constituent la première tranche. Le renouvellement/révocation des jetons, la limitation des tentatives, le changement obligatoire du premier mot de passe et l'initialisation du premier administrateur restent à implémenter. Les contrôles métier par permission devront être ajoutés à mesure que les modules API seront développés.
