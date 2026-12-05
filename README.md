# Astra-School

Application web de gestion scolaire conçue pour les lycées maliens.

## Objectif

Fournir aux établissements un outil simple pour gérer les élèves, les classes, les présences, les notes, les paiements et les accès des utilisateurs. La première version privilégie les fonctionnalités essentielles et une architecture facile à maintenir.

## Stack technique

- **Backend :** Java, Spring Boot, Spring Security, API REST
- **Frontend :** React, TypeScript, Vite, Tailwind CSS, Lucide React
- **Base de données :** PostgreSQL
- **Authentification :** JWT
- **Architecture :** monolithe modulaire

## Périmètre fonctionnel initial

1. Authentification et gestion des utilisateurs
2. Gestion des élèves et de leurs inscriptions
3. Gestion des années scolaires, niveaux, classes et séries
4. Gestion des enseignants et du personnel
5. Suivi des présences, absences et retards
6. Saisie des notes et calcul des moyennes
7. Suivi simple des frais scolaires et paiements
8. Tableau de bord et rapports essentiels

Les niveaux, séries, matières, coefficients et années scolaires doivent être configurables par établissement. Les règles de calcul des moyennes et bulletins seront définies selon les paramètres pédagogiques retenus par le lycée, sans imposer arbitrairement une formule unique.

## Rôles de départ

- **ADMIN** : configuration et administration de l'application
- **DIRECTEUR** : supervision et consultation des données de l'établissement
- **SECRETAIRE** : inscriptions et dossiers des élèves
- **SURVEILLANT** : présences, absences et retards
- **COMPTABLE** : frais scolaires, paiements et reçus
- **ENSEIGNANT** : saisie des notes et suivi pédagogique

Les autorisations seront contrôlées côté backend. Masquer une page dans React ne constitue pas une protection suffisante.

## Structure cible du dépôt

```text
Astra-School/
├── backend/
│   ├── src/main/java/.../
│   │   ├── config/
│   │   ├── controller/
│   │   ├── dto/
│   │   ├── entity/
│   │   ├── repository/
│   │   ├── security/
│   │   ├── service/
│   │   └── exception/
│   └── src/main/resources/
└── frontend/
    └── src/
        ├── api/
        ├── components/
        ├── layouts/
        ├── pages/
        ├── routes/
        ├── types/
        └── utils/
```

## Principes de conception

- Interface en français et adaptée aux écrans mobiles et ordinateurs.
- Données propres à un établissement dans la première version.
- Contrôle des rôles et permissions côté serveur.
- Validation des données côté frontend et backend.
- Pas de suppression physique des données scolaires sensibles sans règle métier explicite.
- Configuration par variables d'environnement ; aucun secret ne doit être versionné.
- Prévoir un fonctionnement sur réseau local. Le mode hors ligne complet et la synchronisation seront étudiés séparément avant d'être annoncés comme disponibles.

## Plan de réalisation

### Phase 1 — Fondations
Structure du backend et du frontend, configuration PostgreSQL, gestion des erreurs, authentification et rôles.

### Phase 2 — Scolarité
Années scolaires, classes, séries, matières, élèves et inscriptions.

### Phase 3 — Vie scolaire et pédagogie
Présences, notes, calcul des moyennes et bulletins.

### Phase 4 — Comptabilité simple
Frais scolaires, paiements, reçus et suivi des soldes.

### Phase 5 — Finalisation
Tableaux de bord, tests, documentation et préparation au déploiement.

## État du projet

Le dépôt démarre avec cette spécification. Les fonctionnalités seront développées progressivement et validées par étapes.
