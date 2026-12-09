# API — Emplois du temps et salles

Le module V16 gère les emplois du temps hebdomadaires des classes du lycée. Les jours utilisent la numérotation ISO : lundi = 1, mardi = 2, mercredi = 3, jeudi = 4, vendredi = 5, samedi = 6. Le dimanche n'est pas planifiable.

## Consulter un emploi du temps

`GET /api/pedagogy/timetable?academicYearId={uuid}&schoolClassId={uuid}`

Permission : `SCHEDULE_READ`.

Le paramètre `schoolClassId` est facultatif. Sans ce paramètre, les créneaux de toutes les classes de l'année sont retournés, dans la limite du périmètre de l'utilisateur.

- Censeur, Proviseur, Surveillant général, Secrétaire et Administrateur : consultation des créneaux non annulés, y compris les brouillons.
- Enseignant : uniquement ses propres créneaux publiés. Le filtre par identifiant d'enseignant est appliqué côté serveur ; un enseignant ne peut pas demander l'emploi du temps d'un collègue.

Chaque créneau comprend la classe, la matière, l'enseignant, la salle, le jour, les heures et le statut (`DRAFT` ou `PUBLISHED`).

## Salles

### Lister les salles

`GET /api/pedagogy/timetable/rooms?activeOnly=true`

Permission : `SCHEDULE_READ`. Avec `activeOnly=false`, les salles désactivées sont également visibles.

### Créer une salle

`POST /api/pedagogy/timetable/rooms`

Permission : `SCHEDULE_MANAGE` (Censeur et Administrateur).

```json
{
  "code": "SALLE-02",
  "name": "Salle 2",
  "capacity": 45
}
```

Le code est unique. La capacité est facultative mais, si elle est fournie, doit être positive.

### Désactiver une salle

`POST /api/pedagogy/timetable/rooms/{id}/deactivate`

Permission : `SCHEDULE_MANAGE`. Une salle encore utilisée par un créneau en brouillon ou publié ne peut pas être désactivée.

## Créneaux hebdomadaires

### Créer un créneau en brouillon

`POST /api/pedagogy/timetable/entries`

Permission : `SCHEDULE_MANAGE`.

```json
{
  "teacherAssignmentId": "00000000-0000-0000-0000-000000000000",
  "roomId": "00000000-0000-0000-0000-000000000000",
  "weekday": 1,
  "startTime": "08:00:00",
  "endTime": "09:00:00"
}
```

`roomId` peut être `null` si le cours n'a pas encore de salle attribuée. L'affectation pédagogique détermine la classe, la matière, l'enseignant et l'année scolaire ; ces identifiants ne sont donc pas acceptés séparément dans le corps de la requête.

Une année clôturée, une affectation inactive, une salle inactive, une plage horaire invalide ou un conflit entraîne le refus de l'opération.

### Modifier un brouillon

`PATCH /api/pedagogy/timetable/entries/{id}`

Permission : `SCHEDULE_MANAGE`. Le même corps JSON que pour la création est attendu. Seuls les créneaux en brouillon sont modifiables.

### Publier un créneau

`POST /api/pedagogy/timetable/entries/{id}/publish`

Permission : `SCHEDULE_MANAGE`.

La publication rend le créneau visible aux enseignants concernés. Le créneau publié devient immuable.

### Annuler un créneau

`POST /api/pedagogy/timetable/entries/{id}/cancel`

Permission : `SCHEDULE_MANAGE`.

```json
{ "reason": "Changement exceptionnel de salle et d'organisation." }
```

Un créneau publié ne peut pas être modifié directement. Il faut l'annuler avec un motif, puis créer un nouveau créneau. Les données annulées sont conservées pour l'audit.

## Détection des conflits

La base de données refuse les chevauchements horaires pour :
- une même classe ;
- un même enseignant, même s'il intervient dans plusieurs classes ;
- une même salle.

Les intervalles sont considérés comme semi-ouverts : un cours de 08:00 à 09:00 peut être suivi d'un autre cours à 09:00. Les contrôles sont exécutés en base avec des verrous transactionnels pour éviter les conflits créés simultanément par deux utilisateurs.

Les créneaux sont hebdomadaires et ne gèrent pas encore les exceptions calendaires (jours fériés, compositions, remplacements ponctuels, semaines spéciales). Ces fonctions feront l'objet d'une évolution distincte.

## Permissions

- **Censeur** : création, modification, publication et annulation des emplois du temps ; gestion des salles.
- **Proviseur** : consultation et supervision.
- **Surveillant général** : consultation.
- **Secrétaire** : consultation pour l'appui administratif.
- **Enseignant** : consultation de ses propres cours publiés uniquement.
- **Administrateur** : droits complets.
- **Promoteur et Économe** : pas d'accès par défaut.

Toutes les créations, modifications, publications, annulations et opérations sur les salles sont journalisées dans `audit_log`.


## Interface utilisateur

L'espace React « Emplois du temps et examens » permet au Censeur de :
- consulter les créneaux de l'année et filtrer par classe ;
- créer et modifier les créneaux en brouillon à partir des affectations pédagogiques actives ;
- affecter une salle facultative, choisir le jour et les heures, puis publier ou annuler avec motif ;
- créer et désactiver des salles, avec affichage de leur capacité et de leur état.

L'interface affiche les créneaux publiés et les brouillons autorisés par le périmètre du compte. Elle ne permet pas de modifier un créneau publié : il doit être annulé avec motif puis recréé. La sélection de classe est facultative pour les rôles qui n'ont pas accès au catalogue des classes.
