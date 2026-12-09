# API — Compositions et examens blancs

Le module organise les épreuves de type `COMPOSITION` et `EXAMEN_BLANC` déjà enregistrées dans le module des évaluations. Il ne crée pas un second système de notes : les notes restent saisies et validées via les API pédagogiques existantes.

## Règles métier

- Une épreuve est liée à une évaluation existante, à une classe, une matière, un enseignant, une période et une année scolaire.
- La date de l'épreuve est celle de l'évaluation ; la séance ajoute les heures et la salle.
- L'année et la période doivent être ouvertes.
- La salle doit être active et sa capacité, lorsqu'elle est renseignée, doit couvrir l'effectif inscrit actif.
- La liste des candidats est constituée automatiquement à partir des inscriptions actives de la classe au moment de la planification.
- Au moins un surveillant doit être désigné. Il doit s'agir d'un compte actif ayant le rôle `ENSEIGNANT` ou `SURVEILLANT_GENERAL`.
- Une même classe, une même salle ou un même surveillant ne peuvent être affectés à deux épreuves qui se chevauchent le même jour.
- Les créneaux sont contrôlés par PostgreSQL avec verrous transactionnels pour prévenir les conflits concurrents.

## Consulter le calendrier

`GET /api/pedagogy/exams?academicYearId={uuid}&schoolClassId={uuid}`

Permission : `EXAM_READ`. `schoolClassId` est facultatif.

La réponse comprend l'évaluation, la classe, la matière, l'enseignant responsable, la salle, les horaires, le statut, le nombre de candidats et les surveillants.

- Censeur, Proviseur, Surveillant général, Secrétaire et Administrateur : périmètre autorisé par leur permission.
- Enseignant : uniquement les épreuves publiées ou terminées dont il est l'enseignant responsable ou un surveillant désigné.

## Planifier une épreuve

`POST /api/pedagogy/exams/sessions`

Permission : `EXAM_MANAGE` (Censeur et Administrateur).

```json
{
  "assessmentId": "00000000-0000-0000-0000-000000000000",
  "roomId": "00000000-0000-0000-0000-000000000000",
  "startTime": "08:00:00",
  "endTime": "10:00:00",
  "instructions": "Les téléphones doivent être éteints et rangés.",
  "supervisorIds": [
    "00000000-0000-0000-0000-000000000000"
  ]
}
```

L'évaluation doit être de type `COMPOSITION` ou `EXAMEN_BLANC`, en brouillon ou ouverte. La séance est créée en statut `DRAFT`. La liste des candidats est générée automatiquement. Une classe sans inscription active ne peut pas être planifiée.

## Modifier un brouillon

`PATCH /api/pedagogy/exams/sessions/{sessionId}`

Permission : `EXAM_MANAGE`. Le même corps que pour la création est attendu. L'évaluation de rattachement ne peut pas être remplacée, afin de préserver la liste initiale des candidats. La salle, les horaires, les consignes et les surveillants peuvent être ajustés tant que l'épreuve est en brouillon.

## Publier une épreuve

`POST /api/pedagogy/exams/sessions/{sessionId}/publish`

Permission : `EXAM_MANAGE`.

La publication rend l'épreuve et la liste des candidats consultables par les enseignants concernés. Une épreuve publiée ne peut plus être déplacée ou modifiée. En cas de changement nécessaire, elle doit être annulée avec un motif puis recréée.

## Liste des candidats et émargement

### Consulter les candidats

`GET /api/pedagogy/exams/sessions/{sessionId}/candidates`

Permission : `EXAM_READ`. Chaque ligne contient le numéro d'inscription, le numéro d'élève, le nom, le prénom et le statut d'émargement.

### Enregistrer l'émargement

`PUT /api/pedagogy/exams/sessions/{sessionId}/candidates/{enrollmentId}/attendance`

Permission : `EXAM_ATTENDANCE_MANAGE` (Censeur, Surveillant général et Administrateur).

```json
{
  "status": "PRESENT",
  "note": null
}
```

Statuts possibles : `PRESENT`, `ABSENT`, `LATE`, `EXCUSED`. Un motif est obligatoire pour une absence excusée. Le Surveillant général ne peut émarger que les épreuves pour lesquelles il a été désigné. Les opérations sont tracées dans `audit_log`.

## Clôturer une épreuve

`POST /api/pedagogy/exams/sessions/{sessionId}/complete`

Permission : `EXAM_MANAGE`.

La clôture est possible uniquement après publication et lorsque chaque candidat possède un statut d'émargement. La liste et les émargements sont alors verrouillés.

## Annuler une épreuve

`POST /api/pedagogy/exams/sessions/{sessionId}/cancel`

Permission : `EXAM_MANAGE`.

```json
{ "reason": "Report de la composition décidé par la direction." }
```

Une épreuve en brouillon ou publiée peut être annulée avec un motif. Une épreuve terminée ne peut pas être annulée. Les données ne sont jamais supprimées.

## Permissions par rôle

- **Censeur** : planifie, modifie, publie, clôture et annule les épreuves ; peut gérer l'émargement.
- **Proviseur** : consulte le calendrier et supervise.
- **Surveillant général** : consulte les épreuves et effectue l'émargement uniquement lorsqu'il est désigné.
- **Secrétaire** : consulte le calendrier et les listes.
- **Enseignant** : consulte les épreuves dont il est responsable ou surveillant.
- **Administrateur** : accès complet.
- **Promoteur et Économe** : aucun accès par défaut.

## Limites actuelles

Le module gère la planification, les salles, les surveillants, les candidats et l'émargement. Il ne génère pas encore les procès-verbaux imprimables, les convocations, les plans de placement, les feuilles de présence PDF ou les statistiques d'absence aux examens. Les notes restent dans le module d'évaluations et de saisie des notes.


## Interface utilisateur

L'espace React « Compositions et examens blancs » propose :
- le calendrier des épreuves avec date héritée de l'évaluation, horaires, classe, discipline, salle, surveillants et effectif des candidats ;
- la planification à partir d'une évaluation existante de type composition ou examen blanc ;
- la sélection d'un ou plusieurs surveillants actifs (enseignants ou surveillants généraux) ;
- la modification des brouillons, leur publication, leur clôture après émargement complet ou leur annulation motivée ;
- la consultation de la liste des candidats et la saisie des statuts d'émargement.

La date de l'épreuve reste celle de l'évaluation liée ; l'interface ne propose pas une seconde date indépendante. Les absences excusées exigent un motif. L'interface ne produit pas encore les convocations, procès-verbaux ou feuilles d'émargement imprimables : ces documents restent hors du périmètre actuel.

### GET /api/pedagogy/teachers/exam-supervisors

Retourne les comptes actifs ayant le rôle Enseignant ou Surveillant général, pour alimenter la sélection des surveillants.

Permission : `EXAM_MANAGE`.

### GET /api/pedagogy/exams/sessions/{sessionId}/supervisors

Retourne les identifiants des surveillants déjà désignés, afin de permettre la modification d'un brouillon.

Permission : `EXAM_READ`.
