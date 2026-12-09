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
- Routes publiques : `POST /api/auth/login` et `POST /api/setup/first-admin`. La route d'initialisation exige le secret temporaire `ASTRA_BOOTSTRAP_TOKEN` dans l'en-tête `X-Setup-Token` et refuse toute création dès qu'un premier compte existe.
- Le premier compte reçoit uniquement le rôle `ADMINISTRATEUR`. Aucun mot de passe ni secret par défaut n'est fourni par le dépôt ou les migrations.
- Les comptes créés par l'administrateur reçoivent un mot de passe temporaire et doivent le changer avant d'accéder aux autres routes.
- Les opérations de gestion des utilisateurs sont protégées par permissions : `USER_READ`, `USER_CREATE`, `USER_UPDATE`, `USER_DISABLE` et `ROLE_ASSIGN`.
- Les rôles métier et leurs attributions initiales sont décrits dans `docs/MATRICE-ROLES-PERMISSIONS.md` et installés par la migration V6.
- Les droits d'un enseignant doivent être limités côté service aux classes et matières qui lui sont affectées ; une permission générale ne suffit pas.
- Le dernier administrateur actif ne peut pas être désactivé ni perdre son rôle. Un administrateur ne peut pas désactiver son propre compte.
- Les créations, modifications, désactivations, réactivations, changements de rôles et changements de mot de passe sont inscrits dans `audit_log`.
- Le compte et ses permissions sont rechargés depuis PostgreSQL à chaque requête JWT afin que les désactivations et changements de permissions prennent effet immédiatement.

### Initialisation du premier administrateur

Définir temporairement `ASTRA_BOOTSTRAP_TOKEN` sur le serveur, puis appeler `POST /api/setup/first-admin` avec l'en-tête `X-Setup-Token` et les champs `username`, `password` (12 caractères minimum), `firstName`, `lastName`, et éventuellement `email` et `phone`. Après la création, retirer le secret `ASTRA_BOOTSTRAP_TOKEN` de l'environnement du serveur. L'endpoint refuse les initialisations ultérieures même si le secret est encore présent.

**État de réalisation :** connexion JWT, initialisation du premier administrateur, gestion des comptes et rôles, changement obligatoire du premier mot de passe et contrôles de permissions sur les routes d'administration sont implémentés. Le verrouillage temporaire après échecs de connexion est implémenté (5 échecs et 15 minutes par défaut, configurables). Le renouvellement/rotation des jetons reste à réaliser ; les permissions des rôles métier sont installées par migrations et documentées dans la matrice.


## Cloisonnement par année scolaire

Les classes sont rattachées à une année scolaire et les inscriptions relient chaque élève à sa classe pour une année donnée. Les données annuelles (notes, présences, emplois du temps, examens et opérations financières) doivent conserver cette clé de rattachement, directement ou via une relation annuelle vérifiable. Une clôture d'année doit rendre l'historique non modifiable par les opérations ordinaires, sans empêcher sa consultation autorisée. Les tables des notes, présences, emplois du temps, examens, dépenses et paie restent à développer ; leur modèle devra respecter cette règle dès leur création.


## Socle pédagogique annuel (V7)

Le modèle pédagogique sépare les périodes scolaires, les affectations des enseignants, les coefficients des matières, les évaluations et les notes. Chaque structure est reliée à une année scolaire, directement ou par une affectation annuelle. Les évaluations sont associées à une période et à une affectation classe/matière. Une note ne peut concerner qu'un élève inscrit dans cette classe pour la même année.

Les périodes (trimestres, semestres ou périodes personnalisées), types d'évaluation, barèmes et coefficients sont paramétrables. Le système ne présume pas d'une formule de moyenne ou de passage non validée par l'établissement.

La Secrétaire et les enseignants disposent de la permission de saisie `GRADE_ENTRY`. Le Censeur dispose de `GRADE_REVIEW` et des permissions de configuration pédagogique. La permission seule ne suffit pas : les futurs services devront vérifier l'affectation réelle, le périmètre de classe/matière, l'année ouverte et le statut de l'évaluation. Les notes validées ne sont pas modifiables directement.


## Calcul des moyennes et bulletins

La migration V13 applique par défaut l'article 6 de l'arrêté n°94-9439/MESSRS-CAB du 30 septembre 1994 publié au Journal officiel du Mali du 15 janvier 1995. Pour chaque discipline, la moyenne trimestrielle est calculée en donnant un poids 1 à la moyenne des notes de classe et un poids 2 à la composition. Les moyennes disciplinaires sont ensuite pondérées par les coefficients des matières.

Le Proviseur dispose de la permission GRADING_POLICY_MANAGE pour configurer les pondérations et paramètres avant publication. Le Censeur et l'Administrateur disposent également de cette permission. Les paramètres appliqués sont conservés dans l'instantané du bulletin.

Le bulletin annuel utilise les seuls bulletins trimestriels publiés disponibles. Le diviseur est le nombre de trimestres disponibles (un, deux ou trois), afin de ne pas pénaliser automatiquement une classe qui n'a pas pu terminer les trois trimestres en raison de perturbations. La table annual_report_card conserve les moyennes trimestrielles retenues et l'instantané du résultat annuel.


## Emplois du temps hebdomadaires

Le module d'emploi du temps s'appuie sur les affectations pédagogiques existantes : une séance référence une affectation active, ce qui garantit la cohérence entre enseignant, matière, classe et année scolaire. Les salles sont gérées dans un référentiel dédié. Les créneaux hebdomadaires couvrent du lundi au samedi et possèdent un cycle brouillon / publié / annulé. Les conflits de classe, d'enseignant et de salle sont contrôlés en base, y compris lors d'écritures concurrentes. Les séances publiées sont immuables et leur annulation est motivée et auditée.


## Organisation des compositions et examens blancs

Le module d'examens réutilise les évaluations pédagogiques de type `COMPOSITION` et `EXAMEN_BLANC`. Une séance d'examen ajoute la salle, les heures, les surveillants et une liste de candidats issue des inscriptions actives de la classe. Les contrôles de capacité et de chevauchement sont effectués en base : classe, salle et surveillant. Le Surveillant général réalise l'émargement des séances auxquelles il est affecté ; les notes restent gérées par le workflow pédagogique de saisie et validation existant.


## Administration et configuration institutionnelle

Le profil unique de l'établissement est géré par `GET/PUT /api/establishment`. Il contient le nom officiel, la devise, l'adresse, les contacts, l'Académie d'Enseignement, le CAP, le pays et les informations complémentaires. Le Proviseur peut modifier ce profil ; les profils Promoteur, Secrétaire et autres fonctions ne disposent que de la lecture lorsque leur rôle leur accorde cette permission. Chaque modification est auditée.

Les années scolaires sont administrées par `/api/academic-years` selon le cycle planifiée → ouverte → clôturée. Le Proviseur peut créer, ouvrir et clôturer une année. Une seule année peut être ouverte à la fois. La clôture n'efface pas les données et conserve la consultation historique.

L'espace d'administration React regroupe le profil établissement, le calendrier des années et les comptes utilisateurs. La gestion des comptes s'appuie sur les permissions distinctes de lecture, création, modification, désactivation et attribution des rôles. Les nouveaux comptes doivent changer leur mot de passe temporaire à la première connexion. Les rôles sont attribués explicitement ; aucun rôle métier n'est sélectionné automatiquement dans le formulaire.

**Limite actuelle du profil :** le champ du logo accepte pour l'instant un chemin de fichier local déjà présent sur le serveur. Le téléversement sécurisé, le contrôle du type/poids du fichier et la livraison du logo via une route locale dédiée restent à développer. Les documents officiels imprimables et leurs instantanés définitifs restent également dans le module documentaire différé.
