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
