# Astra-School

Application de gestion scolaire conçue pour **un seul établissement privé d'enseignement secondaire général au Mali**, avec fonctionnement sans Internet sur le réseau local de l'établissement.

## Objectifs et règles confirmées

Astra-School centralise les dossiers et inscriptions des élèves, l'organisation pédagogique, les notes, les résultats annuels, la vie scolaire, les emplois du temps, les compositions/examens blancs et les opérations financières.

Règles financières :
| Frais | Élève régulier | Élève non régulier |
|---|---|---|
| Scolarité | Non applicable | Applicable |
| Tenue scolaire | Applicable | Applicable |
| Masse de garantie | Applicable | Applicable |

L'inscription initiale ordinaire se fait en 10e année. Les années suivantes relèvent de la progression annuelle ou du redoublement ; le dossier et le matricule de l'élève sont conservés.

## Stack technique

- **Backend :** Java 21, Spring Boot 3.5, Spring Security, API REST.
- **Frontend :** React 18, TypeScript, Vite, Tailwind CSS, Lucide React.
- **Base de données :** PostgreSQL 16.
- **Migrations :** Flyway.
- **Déploiement :** Docker Compose, Nginx et serveur local sur le LAN.

## Fonctionnalités présentes sur la branche de fondations

- Authentification JWT, initialisation du premier administrateur, changement de mot de passe et gestion des rôles/utilisateurs.
- Gestion des élèves, responsables, inscriptions, progressions, transferts, départs et archivage.
- Organisation pédagogique, affectations, périodes, évaluations, saisie et validation des notes.
- Prévisualisation et publication des bulletins trimestriels et annuels.
- Classements et workflow des conseils de classe.
- Présences, retards et suivi disciplinaire.
- Emplois du temps, salles, compositions, examens blancs et émargement.
- Barèmes, créances, paiements partiels, reçus et annulations traçables.
- Administration du profil établissement et des années scolaires.

Les documents scolaires imprimables (procès-verbaux, convocations, attestations, certificats et bulletins PDF) ont été volontairement différés. Le téléversement du logo depuis l'interface n'est pas encore disponible.

## Fonctionnement local

Le serveur de l'établissement héberge l'API, PostgreSQL et l'interface web. Les postes accèdent à l'application par navigateur sur le réseau local. Internet n'est pas requis pour les opérations courantes après préparation et chargement des images Docker.

« Hors ligne » signifie sans Internet, mais avec le serveur local et le LAN disponibles. Si le serveur ou le réseau local tombe, les opérations nécessitant la base centrale sont interrompues ; aucune synchronisation multi-postes différée n'est prétendue.

## Documentation

- [Cahier des charges](docs/CAHIER_DES_CHARGES.md)
- [Architecture technique](docs/ARCHITECTURE.md)
- [Modèle de données](docs/DATABASE.md)
- [Matrice des rôles et permissions](docs/MATRICE-ROLES-PERMISSIONS.md)
- [Déploiement hors ligne — Windows 10/11](docs/DEPLOIEMENT-WINDOWS-10-11.md)
- [Déploiement hors ligne — guide générique](docs/DEPLOIEMENT-HORS-LIGNE.md)
- [API d'administration](docs/API-ADMINISTRATION.md)
- [API des années scolaires](docs/API-ANNEES-SCOLAIRES.md)

## Démarrage en développement

Créer un fichier \`.env\` à partir de \`.env.example\`, remplacer les secrets et lancer :

\`\`\`bash
docker compose up -d
\`\`\`

Pour une installation hors ligne, il faut d'abord construire les images sur une machine de préparation et les exporter ; suivre [le guide de déploiement](docs/DEPLOIEMENT-HORS-LIGNE.md).

## État du projet

La branche \`feature/fondations-astra-school\` contient les fondations backend et les interfaces métier principales. Les workflows CI servent à vérifier la compilation et la préparation technique des livrables. La recette fonctionnelle avec les utilisateurs de l'établissement reste une étape de mise en service, distincte du développement. Le déploiement sur le matériel réel, les tests de recette avec les utilisateurs du lycée, la procédure de sauvegarde/restauration en conditions réelles et le module documentaire restent à valider ou à réaliser.
