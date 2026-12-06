# API pédagogique — premières routes

Base URL locale : `/api`

Toutes les routes ci-dessous nécessitent un JWT Bearer valide. Les permissions sont contrôlées côté serveur avec Spring Security.


## Classes, matières et référentiels pédagogiques

### Charger les référentiels

`GET /api/pedagogy/references`

Permissions : `CLASS_MANAGE` ou `SUBJECT_CATALOG_READ`.

Retourne les niveaux configurés, les séries actives et les matières actives. L'annuaire des enseignants est séparé et réservé aux responsables des affectations.

### Consulter les classes d'une année

`GET /api/pedagogy/classes?academicYearId={uuid}`

Permissions : `CLASS_MANAGE`, `ENROLLMENT_READ` ou `TEACHER_ASSIGNMENT_READ`.

Les classes sont triées par niveau, série puis nom. La réponse indique la capacité et le nombre d'inscriptions actives. Un enseignant ne reçoit que les classes pour lesquelles il possède une affectation active ; les responsables pédagogiques disposent du périmètre autorisé par leurs permissions.

### Créer une classe

`POST /api/pedagogy/classes`

Permission : `CLASS_MANAGE` (Proviseur, Censeur, Administrateur).

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "classLevelId": "00000000-0000-0000-0000-000000000000",
  "seriesId": null,
  "name": "10e A",
  "capacity": 45
}
```

La classe ne peut être créée que dans une année ouverte. Le niveau doit exister et la série, si renseignée, doit être active. L'identité d'une classe est unique par année, niveau, série et nom.

### Désactiver une classe

`POST /api/pedagogy/classes/{id}/deactivate`

Permission : `CLASS_MANAGE`.

Une classe contenant des inscriptions actives ou des affectations pédagogiques actives ne peut pas être désactivée. Les données historiques sont conservées.

### Consulter le catalogue des matières

`GET /api/pedagogy/subjects`

Permissions : `SUBJECT_CATALOG_READ` ou `SUBJECT_CATALOG_MANAGE`.

### Créer ou modifier une matière

`POST /api/pedagogy/subjects` et `PATCH /api/pedagogy/subjects/{id}`

Permission : `SUBJECT_CATALOG_MANAGE` (Censeur et Administrateur).

```json
{ "code": "MATH", "name": "Mathématiques" }
```

Le code est normalisé en majuscules et doit être unique.

### Désactiver une matière

`POST /api/pedagogy/subjects/{id}/deactivate`

Permission : `SUBJECT_CATALOG_MANAGE`.

Une matière utilisée par une affectation active ou un coefficient actif ne peut pas être désactivée.

### Annuaire des enseignants

`GET /api/pedagogy/teachers`

Permission : `TEACHER_ASSIGNMENT_MANAGE`.

Retourne uniquement les comptes actifs possédant le rôle `ENSEIGNANT`, avec les informations minimales nécessaires à une affectation.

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

## État du module pédagogique

Les routes de périodes, affectations des enseignants, coefficients, évaluations, saisie et validation des notes, calculs de moyennes, bulletins trimestriels et annuels, classements et décisions du conseil de classe sont disponibles dans les sections ci-dessous. L'organisation des séances de composition et examens blancs est documentée dans [API-EXAMENS-ET-COMPOSITIONS.md](API-EXAMENS-ET-COMPOSITIONS.md).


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

Cycle autorisé : `DRAFT → OPEN → CLOSED`. L'ouverture exige une affectation active, une période ouverte et une année scolaire ouverte. Une évaluation clôturée n'est pas rouverte par cette route. La saisie des notes est limitée aux évaluations ouvertes.

Les créations et changements de statut sont inscrits dans le journal d'audit. La saisie, la soumission, la validation pédagogique et la publication des bulletins sont décrites dans les sections suivantes.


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


## Règles officielles de calcul des moyennes

Astra-School applique par défaut les modalités de calcul de l'article 6 de l'arrêté n°94-9439/MESSRS-CAB du 30 septembre 1994, publié au Journal officiel de la République du Mali du 15 janvier 1995. Les règles sont préchargées pour chaque année scolaire. Le Proviseur peut les ajuster avant la publication des bulletins de l'année concernée.

### Consulter les règles

`GET /api/pedagogy/grading-policy?academicYearId={uuid}`

Permission : `GRADING_POLICY_READ`.

### Configurer les règles

`PUT /api/pedagogy/grading-policy`

Permission : `GRADING_POLICY_MANAGE` (Proviseur, Censeur et Administrateur).

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "gradeScale": 20,
  "roundingScale": 2,
  "roundingMode": "HALF_UP",
  "missingGradePolicy": "BLOCK_PUBLICATION",
  "minimumSubjectCount": 1,
  "classworkWeight": 1,
  "compositionWeight": 2
}
```

- `gradeScale` : barème de référence, 20 par défaut.
- `classworkWeight` : poids de la moyenne de classe, 1 par défaut.
- `compositionWeight` : poids de la composition, 2 par défaut.
- `roundingScale` : nombre de décimales conservées (0 à 4).
- `roundingMode` : `HALF_UP`, `HALF_EVEN` ou `DOWN`.
- `missingGradePolicy` : `BLOCK_PUBLICATION` bloque la publication si une matière n'a pas sa moyenne de classe ou sa composition ; `EXCLUDE` autorise l'exclusion de cette matière.
- `minimumSubjectCount` : nombre minimal de matières calculables.

Par défaut, la moyenne trimestrielle par discipline est :

`MTD = ((moyenne de classe × 1) + (note de composition × 2)) / 3`

La moyenne de classe est la moyenne arithmétique des notes validées de type `INTERROGATION`, `DEVOIR` et `AUTRE`. La note de composition provient des évaluations de type `COMPOSITION`. Les notes sont ramenées au barème de référence avant calcul. Les coefficients des disciplines pondèrent ensuite la moyenne générale du trimestre.

Les évaluations de type `EXAMEN_BLANC` sont conservées séparément et ne sont pas intégrées automatiquement à la moyenne de classe.

Les paramètres de pondération sont modifiables par le Proviseur, le Censeur ou l'Administrateur tant qu'aucun bulletin n'a été publié et que l'année n'est pas clôturée. Les valeurs utilisées sont figées dans chaque bulletin publié.

### Prévisualiser un bulletin trimestriel

`GET /api/pedagogy/report-cards/preview?enrollmentId={uuid}&schoolPeriodId={uuid}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

La période doit être de type `TRIMESTER`. La prévisualisation retourne les moyennes de classe et de composition, la moyenne de chaque discipline, les coefficients, la moyenne générale, les notes en attente et les blocages éventuels.

### Aperçu à l’écran et contrôles de publication

L’écran « Aperçu des bulletins » consomme directement les routes de prévisualisation ci-dessus. Il affiche, pour chaque matière, la moyenne de classe, la composition, le coefficient, la moyenne disciplinaire, les points pondérés et les volumes de notes validées/en attente. Les motifs de blocage sont affichés avant toute action de publication. L’écran ne recalcule pas les moyennes côté navigateur.

La publication trimestrielle reste réservée à `REPORT_CARD_PUBLISH` et le serveur impose la clôture du trimestre, la validation des notes, les règles de notes manquantes et le seuil minimal de matières. Une publication déjà existante est refusée par la contrainte d’unicité.

### Publier un bulletin trimestriel

`POST /api/pedagogy/report-cards/publish?enrollmentId={uuid}&schoolPeriodId={uuid}`

Permission : `REPORT_CARD_PUBLISH`.

Conditions : trimestre clôturé, notes validées, moyenne de classe et composition disponibles selon le paramétrage, et nombre minimal de matières atteint. Un seul bulletin est autorisé par élève et trimestre.

### Bulletin annuel basé sur les trimestres disponibles

Astra-School prévoit trois trimestres dans le calendrier habituel. En cas de perturbations, un établissement peut n'avoir que deux ou même un seul trimestre exploitable. Le bulletin annuel ne crée jamais de note zéro pour un trimestre absent et ne divise pas systématiquement par trois.

La formule par défaut est :

`MA = somme des moyennes des bulletins trimestriels publiés disponibles / nombre de bulletins trimestriels disponibles`

Seuls les bulletins trimestriels effectivement publiés sont pris en compte. Ainsi, avec deux trimestres publiés à 12 et 14, la moyenne annuelle est 13/20. Avec un seul trimestre publié à 15, elle est 15/20.

### Aperçu annuel à l’écran

L’écran annuel affiche uniquement les bulletins trimestriels publiés, leurs moyennes et leurs dates de publication. Il indique le nombre de trimestres disponibles sur trois, sans fabriquer de trimestre manquant ni de note zéro. La moyenne affichée est la moyenne arithmétique des seuls bulletins disponibles.

La publication annuelle est désactivée dans l’interface tant que l’année n’est pas clôturée ou qu’aucun bulletin trimestriel publié n’est disponible. Le backend répète ces contrôles et conserve un instantané immuable.

### Prévisualiser la moyenne annuelle

`GET /api/pedagogy/report-cards/annual/preview?enrollmentId={uuid}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

Retourne les trimestres effectivement disponibles, leurs moyennes et la moyenne annuelle calculée. La prévisualisation indique également si l'année est clôturée.

### Publier le bulletin annuel

`POST /api/pedagogy/report-cards/annual/publish?enrollmentId={uuid}`

Permission : `REPORT_CARD_PUBLISH`.

L'année scolaire doit être clôturée et au moins un bulletin trimestriel doit être publié. Le bulletin annuel conserve l'instantané des trimestres retenus, leur nombre, la moyenne annuelle et l'en-tête de l'établissement. Un seul bulletin annuel est autorisé par inscription et année.

### Consulter un bulletin annuel publié

`GET /api/pedagogy/report-cards/annual/{id}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

### Consulter un bulletin trimestriel publié

`GET /api/pedagogy/report-cards/{id}`

Permission : `REPORT_CARD_READ` (hors rôle enseignant seul).

Les instantanés publiés sont immuables : une modification ultérieure des paramètres ou de la fiche établissement ne modifie pas les anciens bulletins.


Le traitement des trimestres non réalisés est volontairement fondé sur les bulletins publiés disponibles : aucun trimestre manquant n'est remplacé par une moyenne nulle.


## Parcours de travail dans l'interface Astra-School

L'espace **Périodes et notes** consomme les routes ci-dessus sans contourner les contrôles du backend.

- **Censeur** : crée les trimestres, ouvre et clôture les périodes, crée les évaluations, les ouvre et les clôture, puis examine les notes soumises.
- **Secrétaire** : consulte les évaluations et le cahier de notes, saisit les notes des élèves de la classe concernée et soumet les notes au Censeur. Elle ne dispose pas des actions de validation.
- **Enseignant** : consulte uniquement les évaluations de ses affectations et saisit les notes dans son périmètre d'enseignement.
- **Proviseur** : dispose des consultations et actions de supervision prévues par ses permissions ; il ne remplace pas la saisie quotidienne.
- **Administrateur** : dispose de l'ensemble des droits.

Le cahier de notes affiche aussi les élèves actifs qui n'ont pas encore de note. Les statuts visibles sont : non saisie, saisie, soumise, validée et à corriger. Un rejet doit comporter un motif ; une note validée ne peut pas être écrasée par une saisie ordinaire.

Les transitions sont imposées côté serveur : une période planifiée doit être ouverte avant d'être clôturée ; une évaluation doit être ouverte pour saisir les notes ; seules les notes soumises peuvent être validées ou rejetées. La fermeture d'une période empêche toute nouvelle saisie et préserve les données déjà enregistrées.


## Règles de notation et bulletins

### Consulter les règles de notation d'une année

`GET /api/pedagogy/grading-policy?academicYearId={uuid}`

Permission : `GRADING_POLICY_READ`.

La réponse expose le barème, la précision et le mode d'arrondi, la politique applicable aux notes manquantes, le nombre minimal de matières ainsi que les poids du travail de classe et de la composition.

### Modifier les règles de notation

`PUT /api/pedagogy/grading-policy`

Permission : `GRADING_POLICY_MANAGE`.

Exemple de corps :

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "gradeScale": 20,
  "roundingScale": 2,
  "roundingMode": "HALF_UP",
  "missingGradePolicy": "BLOCK_PUBLICATION",
  "minimumSubjectCount": 1,
  "classworkWeight": 1,
  "compositionWeight": 2
}
```

Valeurs de `roundingMode` : `HALF_UP`, `HALF_EVEN`, `DOWN`. Valeurs de `missingGradePolicy` : `BLOCK_PUBLICATION`, `EXCLUDE`. Le Proviseur doit vérifier les paramètres applicables à l'établissement avant leur utilisation. Les paramètres initiaux sont des valeurs par défaut et ne constituent pas, à eux seuls, une attestation de conformité réglementaire.

Les règles deviennent immuables lorsque l'année est clôturée ou qu'un bulletin a été publié. Les bulletins publiés conservent leurs instantanés de contenu et d'en-tête.

### Prévisualiser un bulletin trimestriel

`GET /api/pedagogy/report-cards/preview?enrollmentId={uuid}&schoolPeriodId={uuid}`

Permission : `REPORT_CARD_READ` et rôle non enseignant. La prévisualisation indique la moyenne, les matières prises en compte, les notes en attente, les éventuels blocages et la possibilité de publication. Elle ne crée aucun bulletin.

### Prévisualiser le bulletin annuel

`GET /api/pedagogy/report-cards/annual/preview?enrollmentId={uuid}`

Permission : `REPORT_CARD_READ` et rôle non enseignant. La moyenne annuelle est calculée sur les seuls bulletins trimestriels publiés disponibles. Si l'année comporte deux trimestres publiés à cause de perturbations, la moyenne est divisée par deux et non par trois.

### Publier un bulletin

Les routes `POST /api/pedagogy/report-cards/publish` et `POST /api/pedagogy/report-cards/annual/publish` exigent `REPORT_CARD_PUBLISH`. Le serveur vérifie les clôtures, la validation des notes et les règles métier. Un bulletin publié est un instantané immuable. Cette API ne constitue pas le module de mise en page ou d'impression des documents scolaires, qui reste distinct.


### Contrôles préalables affichés dans les aperçus

Les prévisualisations indiquent également si un bulletin a déjà été publié pour l'inscription et la période, et si la fiche de l'établissement existe. Pour le trimestre, elles signalent la période non clôturée, l'absence de matière avec moyenne complète exploitable, les notes non validées, les matières incomplètes lorsque la politique l'exige et le minimum de matières non atteint. Pour l'année, elles signalent l'année non clôturée, l'absence de bulletin trimestriel, une publication annuelle déjà existante et l'absence de fiche établissement. Un aperçu sans matière exploitable reste consultable avec une moyenne générale vide et un blocage explicite ; il ne provoque plus une erreur HTTP.


## Tableau de contrôle pédagogique

L'onglet « Tableau de contrôle » est affiché aux profils disposant de `GRADE_REVIEW`, `ACADEMIC_PERIOD_READ`, `ASSESSMENT_READ` et `GRADE_READ` (Censeur, Proviseur selon sa matrice de droits et Administrateur). Il consolide les états des évaluations et des notes à partir des routes de lecture existantes :

- `GET /api/pedagogy/assessments?academicYearId={uuid}` pour les évaluations de l'année ;
- `GET /api/pedagogy/periods?academicYearId={uuid}` pour les trimestres ;
- `GET /api/pedagogy/assessments/{assessmentId}/grades` pour les listes d'élèves et leurs états de notes.

Le tableau présente les notes non saisies, saisies mais non soumises, soumises au Censeur, validées et rejetées. Il détaille ces volumes par trimestre et par évaluation, avec un accès direct au cahier de notes concerné. Les requêtes de détail sont exécutées par lots limités afin d'éviter de lancer simultanément un grand nombre d'appels.

Ce tableau est un outil de surveillance et non un moteur de clôture automatique : il ne clôture ni période ni évaluation, ne valide aucune note et ne déclare pas un bulletin publiable. Les contrôles de coefficients, de matières attendues, de notes manquantes et de publication restent ceux du service de calcul des bulletins. Les enseignants et la Secrétaire ne reçoivent pas cet écran de pilotage puisqu'il requiert `GRADE_REVIEW`.
