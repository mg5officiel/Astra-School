# Recette automatisée du navigateur

## Objectif

La recette Playwright ouvre Astra-School dans Chromium et vérifie le parcours de connexion, l'espace initial et la visibilité des espaces de travail selon le rôle.

## Exécution locale

Depuis le dossier `frontend` :

```bash
npm install
npx playwright install chromium
npm run test:e2e
```

Les traces et captures d'écran des tests échoués sont conservées dans le dossier de résultats Playwright local.

## Couverture actuelle

- Connexion simulée pour les rôles Secrétaire, Surveillant général, Censeur, Enseignant, Proviseur, Administrateur, Économe et Promoteur.
- Vérification de l'espace initial attendu pour chacun de ces rôles.
- Vérification de la visibilité des entrées de navigation autorisées.
- Vérification que l'enseignant ne voit pas l'annuaire général des élèves ni les conseils de classe.
- Vérification que la secrétaire peut ouvrir le cahier de notes en plus de la gestion des élèves.
- Détection des erreurs JavaScript non interceptées dans les pages testées.

## Isolation et limites

Les réponses HTTP de l'API sont simulées par Playwright. Ces tests vérifient le comportement de l'interface et ne créent ni comptes ni données dans PostgreSQL. Ils ne constituent donc pas une preuve d'autorisation backend.

Les permissions backend doivent continuer à être vérifiées par les tests Spring Boot/PostgreSQL. Une recette complémentaire avec backend et base de données réels devra couvrir les scénarios métier : création d'élève, admission en 10e, progression annuelle, saisie et validation des notes, publication des bulletins, présence, examens et encaissement.

## Intégration continue

Le workflow Frontend CI exécute successivement :

1. Installation des dépendances Node.js.
2. Vérification TypeScript et compilation Vite.
3. Installation de Chromium.
4. Exécution des tests Playwright.

Les tests sont déclenchés sur les changements du frontend et du workflow sur `feature/fondations-astra-school`, ainsi que sur les pull requests vers `main`.

## Comptes de test

Les identifiants sont générés dans le code des tests et le point de connexion est simulé. Aucun mot de passe réel ou secret d'établissement ne doit être placé dans les tests E2E.
