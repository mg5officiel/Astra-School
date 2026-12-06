# API pédagogique — premières routes

Base URL locale : `/api`

Toutes les routes ci-dessous nécessitent un JWT Bearer valide. Les permissions sont contrôlées côté serveur avec Spring Security.

## Périodes scolaires

### Lister les périodes

`GET /api/pedagogy/periods?academicYearId={uuid}`

Permission : `ACADEMIC_PERIOD_READ`

Retourne les périodes de l'année, triées par numéro d'ordre puis date de début.

### Créer une période

`POST /api/pedagogy/periods`

Permission : `ACADEMIC_PERIOD_MANAGE`

Exemple de corps :

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "code": "T1",
  "label": "Premier trimestre",
  "periodType": "TRIMESTER",
  "sequenceNumber": 1,
  "startDate": "2026-10-01",
  "endDate": "2026-12-31"
}
```

Valeurs possibles pour `periodType` : `TRIMESTER`, `SEMESTER`, `CUSTOM`. Le code doit être unique dans l'année. Les dates doivent rester dans les limites de l'année scolaire et ne pas chevaucher une autre période. La création est refusée si l'année est clôturée.

### Ouvrir ou clôturer une période

`PATCH /api/pedagogy/periods/{id}/status`

Permission : `ACADEMIC_PERIOD_MANAGE`

Corps :

```json
{ "status": "OPEN" }
```

Cycle autorisé : `PLANNED → OPEN → CLOSED`. L'année scolaire doit elle-même être ouverte pour ouvrir une période. Une période clôturée ne peut pas être rouverte par cette route.

## Traçabilité

La création et les changements de statut sont enregistrés dans `audit_log` avec l'identifiant de l'utilisateur connecté. Les erreurs de validation métier sont retournées avec un statut HTTP adapté (400, 404 ou 409).

## Routes à venir

Les routes pour les affectations des enseignants, coefficients, évaluations, saisie des notes, soumission et validation pédagogique seront ajoutées après les tests de ce premier sous-module.


## Affectations des enseignants

### Lister les affectations

`GET /api/pedagogy/teacher-assignments?academicYearId={uuid}`

Paramètre optionnel : `schoolClassId`. Permission : `TEACHER_ASSIGNMENT_READ`.

### Créer une affectation

`POST /api/pedagogy/teacher-assignments`

Permission : `TEACHER_ASSIGNMENT_MANAGE`.

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "schoolClassId": "00000000-0000-0000-0000-000000000000",
  "subjectId": "00000000-0000-0000-0000-000000000000",
  "teacherUserId": "00000000-0000-0000-0000-000000000000",
  "weeklyHours": 4
}
```

Le compte enseignant doit être actif et porter le rôle `ENSEIGNANT`. La classe doit appartenir à l'année demandée et la matière doit être active. Une affectation déjà utilisée par une évaluation ne peut pas être réattribuée : il faut la désactiver et en créer une nouvelle.

### Désactiver une affectation

`POST /api/pedagogy/teacher-assignments/{id}/deactivate`

Permission : `TEACHER_ASSIGNMENT_MANAGE`. La désactivation est tracée et ne supprime ni les évaluations ni les notes historiques.


Les enseignants qui consultent cette route ne voient que leurs propres affectations. Le Censeur, le Proviseur et l'Administrateur disposent du périmètre de consultation correspondant à leurs permissions.


## Coefficients des matières

### Consulter les coefficients

`GET /api/pedagogy/subject-coefficients?academicYearId={uuid}`

Paramètres facultatifs : `schoolClassId`, `subjectId`. Permission : `SUBJECT_COEFFICIENT_READ`.

Un enseignant ne reçoit que les coefficients des couples classe/matière pour lesquels il possède une affectation active. La Secrétaire, le Censeur et l'Administrateur voient le périmètre autorisé par leurs permissions.

### Créer un coefficient

`POST /api/pedagogy/subject-coefficients`

Permission : `SUBJECT_COEFFICIENT_MANAGE` (Censeur et Administrateur).

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "schoolClassId": "00000000-0000-0000-0000-000000000000",
  "subjectId": "00000000-0000-0000-0000-000000000000",
  "coefficient": 3
}
```

Un seul coefficient est autorisé par matière, classe et année scolaire. Le coefficient doit être strictement positif.

### Modifier un coefficient

`PATCH /api/pedagogy/subject-coefficients/{id}`

Corps : `{ "coefficient": 4 }`. Permission : `SUBJECT_COEFFICIENT_MANAGE`.

### Désactiver un coefficient

`POST /api/pedagogy/subject-coefficients/{id}/deactivate`

Permission : `SUBJECT_COEFFICIENT_MANAGE`.

**Protection de l'historique :** dès qu'une note a été enregistrée dans une évaluation de la matière concernée, le coefficient ne peut plus être modifié ni désactivé. Les coefficients d'une année clôturée sont également immuables. Les changements autorisés sont inscrits dans le journal d'audit.


## Évaluations

### Lister les évaluations

`GET /api/pedagogy/assessments?academicYearId={uuid}`

Paramètre facultatif : `schoolClassId`. Permission : `ASSESSMENT_READ`.

Les enseignants ne voient que les évaluations liées à leurs propres affectations. La Secrétaire, le Censeur et l'Administrateur voient le périmètre autorisé par leurs permissions.

### Créer une évaluation

`POST /api/pedagogy/assessments`

Permission : `ASSESSMENT_MANAGE` (Censeur et Administrateur).

```json
{
  "teacherAssignmentId": "00000000-0000-0000-0000-000000000000",
  "schoolPeriodId": "00000000-0000-0000-0000-000000000000",
  "title": "Devoir de mathématiques n°1",
  "assessmentType": "DEVOIR",
  "assessmentDate": "2026-11-12",
  "maxScore": 20,
  "coefficient": 1
}
```

Types admis : `INTERROGATION`, `DEVOIR`, `COMPOSITION`, `EXAMEN_BLANC`, `AUTRE`. Le barème et le coefficient doivent être strictement positifs. La date doit appartenir à la période choisie et l'affectation doit être active. L'évaluation et l'affectation doivent appartenir à la même année scolaire.

### Ouvrir ou clôturer une évaluation

`PATCH /api/pedagogy/assessments/{id}/status`

Permission : `ASSESSMENT_MANAGE`.

Pour ouvrir : `{ "status": "OPEN" }`. Pour clôturer : `{ "status": "CLOSED" }`.

Cycle autorisé : `DRAFT → OPEN → CLOSED`. L'ouverture exige une affectation active, une période ouverte et une année scolaire ouverte. Une évaluation clôturée n'est pas rouverte par cette route. La saisie des notes sera limitée aux évaluations ouvertes.

Les créations et changements de statut sont inscrits dans le journal d'audit. La validation finale des notes et la publication des bulletins seront traitées dans les prochaines étapes.


## Saisie et validation des notes

### Consulter la liste de classe pour une évaluation

`GET /api/pedagogy/assessments/{assessmentId}/grades`

Permission : `GRADE_READ`.

La réponse contient les élèves actifs de la classe, y compris ceux dont la note n'a pas encore été saisie. Les enseignants ne peuvent consulter que les évaluations de leurs propres affectations.

### Saisir ou corriger une note

`PUT /api/pedagogy/assessments/{assessmentId}/grades/{enrollmentId}`

Permission : `GRADE_ENTRY` (Secrétaire, Enseignant et Administrateur).

```json
{
  "score": 15.5,
  "comment": "Bon travail"
}
```

La note doit être comprise entre zéro et le barème de l'évaluation. L'élève doit avoir une inscription active dans la classe et l'année de l'évaluation. La saisie est autorisée uniquement si l'évaluation, la période et l'année sont ouvertes. Un enseignant ne peut intervenir que sur ses propres affectations.

Une note déjà soumise ne peut plus être modifiée par la saisie courante. Si le Censeur la rejette, la Secrétaire ou l'enseignant peut la corriger puis la soumettre à nouveau. Une note validée est verrouillée.

### Soumettre les notes au Censeur

`POST /api/pedagogy/assessments/{assessmentId}/grades/submit`

Permission : `GRADE_ENTRY`.

Soumet toutes les notes encore au statut `ENTERED` de l'évaluation. La réponse indique le nombre de notes soumises.

### Valider ou rejeter une note

`PATCH /api/pedagogy/grades/{gradeId}/review`

Permission : `GRADE_REVIEW` (Censeur, Proviseur et Administrateur).

Valider :

```json
{ "status": "VALIDATED", "comment": "Note vérifiée" }
```

Rejeter :

```json
{ "status": "REJECTED", "comment": "Motif du rejet" }
```

Un motif est obligatoire en cas de rejet. L'identité du réviseur et la date de décision sont conservées. Seules les notes soumises peuvent être examinées. La validation verrouille la note ; le rejet permet une correction et une nouvelle soumission.


## Règles de calcul des moyennes

### Consulter le paramétrage

`GET /api/pedagogy/grading-policy?academicYearId={uuid}`

Permission : `GRADING_POLICY_READ`.

Si aucune règle n'a encore été enregistrée, l'API renvoie des valeurs indicatives avec `configured: false`. La publication reste bloquée jusqu'à l'enregistrement explicite des paramètres.

### Configurer les règles

`PUT /api/pedagogy/grading-policy`

Permission : `GRADING_POLICY_MANAGE` (Censeur et Administrateur).

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "gradeScale": 20,
  "roundingScale": 2,
  "roundingMode": "HALF_UP",
  "missingGradePolicy": "EXCLUDE",
  "minimumSubjectCount": 1
}
```

- `gradeScale` : barème de référence des moyennes (20 par défaut indicatif).
- `roundingScale` : nombre de décimales conservées (0 à 4).
- `roundingMode` : `HALF_UP`, `HALF_EVEN` ou `DOWN`.
- `missingGradePolicy` : `EXCLUDE` exclut une matière sans note validée ; `BLOCK_PUBLICATION` interdit la publication si une matière configurée n'a aucune note validée.
- `minimumSubjectCount` : nombre minimal de matières calculables.

Les notes validées sont ramenées au barème de référence puis moyennées par matière en utilisant le coefficient de chaque évaluation. La moyenne générale est ensuite pondérée par le coefficient de la matière. Les notes non validées bloquent toujours la publication. Les paramètres sont modifiables tant qu'aucun bulletin n'a été publié et que l'année n'est pas clôturée.

### Prévisualiser un bulletin

`GET /api/pedagogy/report-cards/preview?enrollmentId={uuid}&schoolPeriodId={uuid}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

La prévisualisation retourne l'identité de l'élève, la classe, la période, les moyennes par matière, les coefficients, la moyenne générale, le nombre de notes en attente et les éventuels blocages de publication. Elle ne crée aucun document définitif.

### Publier un bulletin

`POST /api/pedagogy/report-cards/publish?enrollmentId={uuid}&schoolPeriodId={uuid}`

Permission : `REPORT_CARD_PUBLISH` (Censeur, Proviseur et Administrateur selon la matrice des rôles).

Conditions : période clôturée, règles de calcul explicitement configurées, nombre minimal de matières atteint et aucune note en attente de validation. Un seul bulletin est autorisé par inscription et période.

La publication enregistre une copie JSON immuable du contenu et de l'en-tête de l'établissement (nom, logo, adresse, contacts, Académie, CAP et informations complémentaires). Une modification ultérieure de la fiche établissement ne réécrit donc pas les bulletins publiés. Une correction ultérieure devra passer par une procédure explicite de révocation/rectification, pas par une modification silencieuse.


### Consulter un bulletin publié

`GET /api/pedagogy/report-cards/{id}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

Retourne les instantanés JSON du bulletin et de son en-tête, ainsi que son identifiant, son statut, sa moyenne générale et les informations de publication. La réponse utilise les données figées au moment de la publication, et non la fiche actuelle de l'établissement.
