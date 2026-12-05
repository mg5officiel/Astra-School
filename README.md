# Astra-School

Application de gestion scolaire conçue pour **un seul lycée privé d'enseignement secondaire général au Mali**, avec fonctionnement sans Internet sur le réseau local de l'établissement.

## Objectifs

Astra-School centralise les dossiers des élèves, les inscriptions, la vie scolaire, les notes, les bulletins et les opérations financières. L'application est conçue pour être simple à utiliser par le personnel de l'établissement et évolutive sans complexité multi-établissements.

## Stack technique

- **Backend :** Java 21, Spring Boot 3.5, Spring Security, API REST.
- **Frontend :** React 18, TypeScript, Vite, Tailwind CSS, Lucide React.
- **Base de données :** PostgreSQL 16+.
- **Migrations :** Flyway.
- **Architecture :** monolithe modulaire, serveur local central et postes clients sur LAN.

## Règles métier financières confirmées

| Frais | Élève régulier | Élève non régulier |
|---|---|---|
| Scolarité | Non applicable | Applicable |
| Tenue scolaire | Applicable | Applicable |
| Masse de garantie | Applicable | Applicable |

Les tarifs sont paramétrables par année scolaire et éventuellement par niveau. Les paiements partiels, les reçus, les soldes et les annulations tracées sont prévus.

## Identité de l'établissement et bulletins

Les informations de l'établissement (nom, logo, devise, adresse, contacts, Académie d'Enseignement, CAP et autres mentions) sont paramétrables. Les bulletins finalisés conservent un instantané de leur en-tête pour préserver les documents historiques.

## Fonctionnement local

Le serveur de l'établissement héberge l'API, PostgreSQL et les fichiers. Les postes accèdent à l'application par navigateur via le réseau local. Internet n'est pas requis pour les opérations courantes. Si le serveur ou le LAN est indisponible, les opérations sur la base centrale sont interrompues : aucune synchronisation locale différée n'est prétendue.

## Documentation

- [Cahier des charges](docs/CAHIER_DES_CHARGES.md)
- [Architecture technique](docs/ARCHITECTURE.md)
- [Modèle de données](docs/DATABASE.md)

## Démarrage de la base locale

```bash
docker compose up -d database
```

Configurer ensuite les variables de connexion PostgreSQL du backend. Remplacer les mots de passe d'exemple avant toute utilisation réelle.

## État du projet

Le dépôt est en phase de fondation. Les migrations initiales du modèle scolaire et financier sont en place ; l'authentification, les écrans métier et les tests d'intégration restent à développer et valider.
