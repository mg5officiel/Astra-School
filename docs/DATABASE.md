# Modèle de données — Astra-School

## Migrations

Les migrations sont exécutées automatiquement par Flyway au démarrage du backend.

- `V1__school_core.sql` : établissement, années scolaires, niveaux, séries, matières, classes, élèves, responsables et inscriptions.
- `V2__finance_and_payments.sql` : types de frais, barèmes, charges individuelles, paiements, affectations, reçus et annulations.
- `V3__users_roles_and_audit.sql` : utilisateurs, rôles, permissions, sessions de renouvellement et journal d'audit.
- `V4__finance_user_references.sql` : rattachement des encaissements, reçus et annulations aux utilisateurs.
- `V5__case_insensitive_usernames.sql` : unicité des noms d'utilisateur sans distinction majuscules/minuscules.

Le schéma est conçu pour PostgreSQL 16 ou supérieur.

## Règles garanties par le schéma

- Une seule fiche d'établissement est autorisée (identifiant technique fixe à 1).
- Une seule année scolaire peut être active à la fois.
- Une inscription ne peut pointer que vers une classe de la même année scolaire.
- Un élève ne peut avoir qu'une inscription par année scolaire.
- Les frais de scolarité ne peuvent être affectés qu'à une inscription dont le statut est `NON_REGULIER`.
- Les frais de tenue scolaire et de masse de garantie peuvent être affectés aux deux statuts.
- Un barème de frais doit correspondre à l'année scolaire de l'inscription et, s'il est ciblé, à son niveau.
- Les affectations de paiements ne peuvent pas dépasser le montant encaissé ni le montant de la charge.

## Paramétrage des frais

Les types de frais de départ sont insérés par la migration :
- `SCOLARITE`
- `TENUE_SCOLAIRE`
- `MASSE_GARANTIE`

Les montants ne sont volontairement pas codés en dur. Ils sont définis dans `fee_schedule` pour chaque année scolaire, avec possibilité de barème par niveau.

Le service métier devra créer les charges d'un élève à partir de son inscription et des barèmes applicables. La base de données applique en plus les garde-fous de cohérence sur le statut de l'élève.

## Paramètres des bulletins

La table `establishment_profile` stocke l'identité de l'établissement. Les champs optionnels doivent être omis de l'en-tête s'ils ne sont pas renseignés. Le logo est référencé par un chemin de stockage local, jamais par une URL distante.

Lorsqu'un bulletin est finalisé, le service devra enregistrer un instantané JSON des paramètres d'en-tête utilisés. Ainsi, une modification ultérieure de l'adresse, du logo ou du nom ne changera pas les bulletins déjà édités.

## Démarrage local

À la racine du dépôt :

```bash
docker compose up -d database
```

Puis, dans `backend`, configurer les variables `DB_URL`, `DB_USERNAME` et `DB_PASSWORD`, puis démarrer l'API avec Maven.

Ne pas utiliser les mots de passe d'exemple en production. Les identifiants définitifs doivent être configurés sur le serveur local et ne doivent jamais être commités.
