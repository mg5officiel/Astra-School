# Cahier des charges — Astra-School

## 1. Contexte et périmètre

Astra-School est une application de gestion destinée à **un seul lycée privé d'enseignement secondaire général au Mali**. La première version est en français, mais son organisation doit permettre l'ajout ultérieur d'autres langues.

Le logiciel fonctionne sur le réseau local de l'établissement, sans dépendance à Internet pour les opérations courantes. Un serveur local central héberge l'API, la base PostgreSQL et les fichiers. Les postes clients utilisent un navigateur sur le même réseau.

## 2. Principes métier

- Une seule entité établissement : aucune gestion multi-école ou multi-tenant.
- Les années scolaires, classes, séries, matières, coefficients et périodes sont configurables.
- Les règles de calcul des moyennes et les paramètres des bulletins sont configurables et validés par la direction ; aucune formule réglementaire n'est codée arbitrairement.
- Les données historiques scolaires et financières sont conservées et auditées.
- Les documents générés doivent rester consultables même si les paramètres changent ensuite.

## 3. Modules fonctionnels

1. Authentification, utilisateurs, rôles et permissions.
2. Paramètres de l'établissement et identité documentaire.
3. Années scolaires, niveaux, classes, séries, matières et périodes.
4. Élèves, responsables légaux, inscriptions et historique.
5. Personnel, enseignants et affectations.
6. Présences, absences, retards et discipline.
7. Évaluations, notes, moyennes et bulletins.
8. Frais, encaissements, reçus et suivi des soldes.
9. États, impressions, sauvegardes et journal d'audit.

## 4. Règles financières confirmées

Le statut de l'élève détermine les frais de scolarité :

| Frais | Élève régulier | Élève non régulier |
|---|---:|---:|
| Scolarité | Non applicable | Applicable |
| Tenue scolaire | Applicable | Applicable |
| Masse de garantie | Applicable | Applicable |

Les montants sont paramétrables par année scolaire. Le système doit permettre les paiements partiels, les échéances, les soldes, les reçus numérotés et l'annulation tracée d'une opération. Une opération financière validée ne doit pas être supprimée silencieusement.

## 5. Informations de l'établissement

Un écran d'administration permet de configurer les données utilisées sur l'en-tête des bulletins et documents : nom officiel, logo, devise, adresse, téléphone, e-mail, Académie d'Enseignement, Centre d'Animation Pédagogique, année scolaire et autres mentions utiles.

Les champs non renseignés restent masqués sur le document. Le logo et les ressources sont stockés localement. Chaque bulletin finalisé conserve un **instantané des informations d'en-tête** utilisées lors de sa génération : une modification ultérieure des paramètres ne modifie pas les anciens bulletins.

## 6. Expérience utilisateur

Chaque écran métier doit gérer explicitement :
- chargement (indicateur ou squelette) ;
- succès (confirmation claire) ;
- erreur (message compréhensible, données saisies préservées et possibilité de réessayer) ;
- état vide (explication et action pertinente).

L'interface doit être utilisable par du personnel non technique. Elle propose au minimum les thèmes clair et sombre, avec préférence persistée localement. Les polices, icônes et ressources nécessaires sont embarquées ou servies localement, sans CDN externe.

## 7. Fonctionnement hors ligne

Le mode retenu est un fonctionnement **hors Internet sur réseau local** avec serveur central. Le serveur local est la source de vérité. Un poste client ne doit pas accepter de fausses écritures locales lorsqu'il ne peut pas joindre l'API ou la base.

Si le serveur ou le réseau local est indisponible, l'interface affiche clairement l'indisponibilité et permet de réessayer. La disponibilité de l'application sur chaque poste dépend du serveur local et du LAN ; un simple cache PWA ne rend pas la base PostgreSQL disponible hors réseau.

## 8. Sécurité et exploitation

- Authentification locale et mots de passe hachés.
- Permissions contrôlées par le backend, pas uniquement par l'interface.
- Journal d'audit pour les opérations sensibles.
- Validation côté client et côté serveur.
- Sauvegardes automatiques locales, copie séparée et tests réguliers de restauration.
- Aucun secret, mot de passe ou fichier .env réel dans Git.
- Accès réseau limité au LAN de l'établissement.

## 9. Périmètre de la première livraison

La première étape technique pose le socle : architecture, configuration, base de données et migrations, gestion des erreurs, authentification et autorisations. Les modules métier sont livrés progressivement et testés avant d'être déclarés opérationnels.
