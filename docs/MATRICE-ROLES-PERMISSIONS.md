# Matrice des rôles et permissions — Astra-School

Cette matrice traduit les responsabilités fonctionnelles validées pour un établissement privé unique d'enseignement secondaire général au Mali.

## Principes

- Le rôle ADMINISTRATEUR conserve tous les droits techniques et fonctionnels.
- Les autres rôles reçoivent uniquement les permissions listées ci-dessous.
- Une permission autorise une action fonctionnelle, mais ne remplace jamais les contrôles de périmètre : année scolaire active, classes affectées, matières enseignées et état de validation.
- Les actions sensibles (annulation d'un paiement, validation d'une dépense, publication d'un bulletin) doivent être journalisées.
- Le Promoteur consulte les indicateurs et états ; il ne saisit ni ne modifie les opérations quotidiennes.
- La Secrétaire saisit les notes. Le Censeur en assure le contrôle pédagogique et la validation.
- Le Proviseur supervise et valide les décisions qui relèvent de la direction ; il ne réalise pas les opérations quotidiennes à la place des responsables.

## Matrice synthétique

| Domaine | Promoteur | Proviseur | Censeur | SG | Économe | Secrétaire | Enseignant |
|---|---|---|---|---|---|---|---|
| Tableau de bord | Global | Global | Pédagogique | Vie scolaire | Financier | Administratif | Ses classes |
| Élèves / inscriptions | Lecture | Supervision + gestion | Lecture | Lecture | Lecture | Création et gestion | Lecture limitée |
| Classes / séries | Lecture | Supervision | Gestion | Lecture de ses classes | — | Lecture | Lecture de ses classes |
| Emplois du temps / examens | — | Supervision | Gestion | Consultation utile | — | Appui administratif | Consultation de ses cours |
| Notes | Lecture des résultats | Supervision | Contrôle / validation | — | — | Saisie | Saisie limitée |
| Bulletins | Consultation | Validation / publication | Préparation / validation pédagogique | — | — | Édition administrative | Consultation |
| Présences / discipline | Indicateurs | Supervision | Consultation | Gestion | — | — | Consultation de ses classes |
| Paiements / recettes | Lecture globale | Supervision | — | — | Gestion | — | — |
| Dépenses | Lecture | Validation | — | — | Saisie / gestion | — | — |
| Paie | Lecture | Supervision | — | — | Gestion | — | — |
| Comptes utilisateurs | — | Lecture limitée | — | — | — | — | — |

La colonne « lecture limitée » ou « consultation » doit être appliquée aux données du périmètre professionnel concerné, jamais comme un accès général non filtré.

## Permissions techniques

Les permissions sont stockées dans `app_permission` et attribuées aux rôles via `role_permission`. La migration `V6__business_role_permissions.sql` ajoute les permissions complémentaires et initialise les attributions des sept rôles métier.

Les permissions complémentaires comprennent notamment :
- finance : `FINANCE_OVERVIEW`, `EXPENSE_READ`, `EXPENSE_MANAGE`, `EXPENSE_APPROVE`, `PAYMENT_REMINDER_MANAGE` ;
- paie : `PAYROLL_READ`, `PAYROLL_MANAGE` ;
- pédagogie : `SCHEDULE_MANAGE`, `EXAM_MANAGE`, `GRADE_ENTRY`, `GRADE_REVIEW` ;
- vie scolaire : `DISCIPLINE_MANAGE` ;
- administration : `CERTIFICATE_ISSUE`, `CORRESPONDENCE_MANAGE` ;
- consultation : `ENROLLMENT_READ`, `REPORTS_READ`.

## Contrôles complémentaires obligatoires avant mise en production

1. **Enseignant** : limiter lecture et saisie aux classes, matières et évaluations qui lui sont affectées. Une permission `GRADE_ENTRY` seule ne suffit pas.
2. **Année scolaire** : toutes les opérations d'écriture doivent porter explicitement l'identifiant de l'année scolaire et vérifier qu'elle est ouverte. Les données historiques restent consultables selon les droits.
3. **Notes** : la saisie par la Secrétaire et les enseignants doit être distincte de la validation par le Censeur ; une note publiée ne doit pas être modifiée sans procédure de correction auditée.
4. **Proviseur** : les validations doivent être matérialisées par des états métier et des traces, pas uniquement par un droit de consultation.
5. **Promoteur** : les données financières doivent être agrégées ou consultables en lecture seule ; aucune permission d'encaissement, de dépense, de paie ou de modification tarifaire ne lui est attribuée.
6. **Paie et dépenses** : les modules et tables correspondants restent à concevoir ; les permissions sont préparées, mais elles ne signifient pas que ces fonctionnalités sont déjà développées.

## Évolution

Toute modification de la matrice doit être versionnée par migration Flyway et documentée. Les permissions ne doivent pas être attribuées manuellement en production sans audit.


## Permissions pédagogiques ajoutées par V7

La migration `V7__pedagogical_foundation.sql` ajoute :
- `ACADEMIC_PERIOD_READ` / `ACADEMIC_PERIOD_MANAGE` ;
- `TEACHER_ASSIGNMENT_READ` / `TEACHER_ASSIGNMENT_MANAGE` ;
- `SUBJECT_COEFFICIENT_READ` / `SUBJECT_COEFFICIENT_MANAGE` ;
- `ASSESSMENT_READ` / `ASSESSMENT_MANAGE`.

Le Censeur configure les périodes, affectations, coefficients et évaluations. La Secrétaire et les enseignants peuvent saisir les notes avec `GRADE_ENTRY), mais la validation relève du Censeur via `GRADE_REVIEW`. L'enseignant doit être filtré par ses affectations effectives. Le Proviseur dispose de droits de consultation et de supervision.

**Attention :** V7 livre le schéma et les attributions initiales de permissions ; les endpoints, services de contrôle de périmètre, écrans, calculs et bulletins restent à implémenter. Les permissions ne constituent pas à elles seules une API fonctionnelle.


## Gestion des années scolaires

La migration V10 introduit `ACADEMIC_YEAR_READ` et `ACADEMIC_YEAR_MANAGE`. Le Proviseur et l'Administrateur peuvent créer, ouvrir et clôturer une année scolaire. Les autres rôles métier disposent uniquement de la consultation du calendrier annuel. Une seule année peut être ouverte/active à la fois.


## Paramétrage des règles de calcul

Le Proviseur peut configurer les règles de calcul des moyennes pour l'année scolaire avec GRADING_POLICY_MANAGE. Le Censeur et l'Administrateur disposent également de cette permission. Les paramètres ne peuvent plus être modifiés après publication d'un bulletin ou clôture de l'année.

Valeurs initiales :
- moyenne de classe : poids 1 ;
- composition : poids 2 ;
- moyenne trimestrielle par discipline : somme pondérée divisée par 3 ;
- moyenne générale trimestrielle : pondération par les coefficients des disciplines ;
- moyenne annuelle : moyenne arithmétique des bulletins trimestriels publiés disponibles, avec un diviseur égal au nombre réel de trimestres publiés.

La publication du bulletin annuel est une action de direction : le Proviseur, le Censeur et l'Administrateur peuvent la déclencher selon les permissions REPORT_CARD_PUBLISH. Le système ne crée aucune note fictive pour un trimestre non réalisé.


## Résultats annuels et décisions du conseil (V14)

- **Promoteur** et **Secrétaire** : `ANNUAL_RESULT_READ` pour consulter les classements et résultats.
- **Censeur** : `ANNUAL_RESULT_READ` et `ANNUAL_DECISION_PROPOSE` pour préparer les propositions du conseil.
- **Proviseur** : consultation, préparation, validation/transmission des décisions et configuration des seuils (`ANNUAL_DECISION_REVIEW`, `ANNUAL_DECISION_POLICY_MANAGE`).
- **Administrateur** : toutes les permissions.
- Les classements ne comprennent que les élèves disposant d'un bulletin annuel publié. Les égalités partagent le même rang.
- Une proposition d'exclusion ne peut pas être approuvée par l'établissement ; elle peut uniquement être transmise à l'autorité compétente.
- Les seuils d'appréciation sont configurables par le Proviseur et constituent des paramètres internes, non des seuils réglementaires nationaux.


## Vie scolaire — présences et discipline (V15)

- **Surveillant général** : `ATTENDANCE_READ`, `ATTENDANCE_MANAGE`, `DISCIPLINE_READ` et `DISCIPLINE_MANAGE` pour tenir les registres, corriger une présence et consigner les incidents.
- **Enseignant** : `ATTENDANCE_READ` uniquement ; l'API limite sa consultation aux classes où il possède une affectation active. Il ne modifie pas les registres.
- **Censeur** : `ATTENDANCE_READ` et `DISCIPLINE_READ` pour le suivi et la consultation.
- **Proviseur** : `ATTENDANCE_READ`, `DISCIPLINE_READ` et `DISCIPLINE_REVIEW` pour superviser et examiner/annuler un incident.
- **Administrateur** : toutes les permissions.
- **Secrétaire, Économe et Promoteur** : pas d'accès nominatif aux données de présence et de discipline par défaut.

Les incidents examinés ou annulés sont verrouillés ; aucune suppression physique n'est autorisée. Une exclusion temporaire est consignée avec ses dates. L'application ne prononce pas d'exclusion définitive et n'automatise pas les sanctions à partir du nombre d'absences.


## Emplois du temps et salles (V16)

- **Censeur** : `SCHEDULE_READ` et `SCHEDULE_MANAGE` pour organiser les créneaux, gérer les salles, modifier les brouillons, publier et annuler les séances.
- **Proviseur** : `SCHEDULE_READ` pour la supervision.
- **Surveillant général** : `SCHEDULE_READ` pour consulter les horaires utiles à la vie scolaire.
- **Secrétaire** : `SCHEDULE_READ` pour l'appui administratif.
- **Enseignant** : `SCHEDULE_READ` limité à ses propres créneaux publiés.
- **Administrateur** : `SCHEDULE_READ` et `SCHEDULE_MANAGE`.
- **Promoteur et Économe** : aucun accès par défaut.

Les contrôles de chevauchement sont réalisés en base pour la classe, l'enseignant et la salle. Un créneau publié est immuable ; son remplacement passe par une annulation motivée et une nouvelle création.


## Compositions et examens blancs (V17–V18)

- **Censeur** : `EXAM_READ`, `EXAM_MANAGE` et `EXAM_ATTENDANCE_MANAGE` ; organise les épreuves, désigne les surveillants, publie, clôture et annule les séances.
- **Proviseur** : `EXAM_READ` pour la supervision.
- **Surveillant général** : `EXAM_READ` et `EXAM_ATTENDANCE_MANAGE` ; émargement limité aux épreuves pour lesquelles il est désigné.
- **Secrétaire** : `EXAM_READ` pour les listes et le suivi administratif.
- **Enseignant** : `EXAM_READ` limité aux épreuves dont il est responsable ou surveillant désigné.
- **Administrateur** : toutes les permissions.
- **Promoteur et Économe** : aucun accès par défaut.

Les notes des compositions et examens blancs restent dans les évaluations existantes. Le module d'examens organise les séances, les salles, les surveillants, les listes de candidats et l'émargement.
