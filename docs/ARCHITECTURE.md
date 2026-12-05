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
