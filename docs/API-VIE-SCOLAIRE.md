# Vie scolaire — présences, retards et discipline

La migration V15 ajoute le suivi des présences et incidents disciplinaires. Les enregistrements sont liés à une inscription annuelle ; les données des années précédentes restent consultables et ne sont pas écrasées.

## Présences et retards

Une présence est enregistrée par élève, date et séance. Les séances disponibles sont `MORNING` et `AFTERNOON`.

Statuts :
- `PRESENT` : présent ;
- `ABSENT` : absent ;
- `LATE` : en retard, avec une durée obligatoire en minutes.

Une absence ou un retard peut être justifié. Dans ce cas, un motif est obligatoire. Une justification ne transforme pas une absence en présence.

### Consulter le registre de classe

`GET /api/school-life/classes/{schoolClassId}/attendance?academicYearId={uuid}&date=2026-10-12&session=MORNING`

Permission : `ATTENDANCE_READ`.

La réponse comprend tous les élèves actifs de la classe. Les élèves sans enregistrement ont les champs d'état de présence à `null), ce qui permet à l'interface de distinguer « non renseigné » de « présent ».

### Enregistrer ou corriger une présence

`PUT /api/school-life/attendance`

Permission : `ATTENDANCE_MANAGE` (Surveillant général et Administrateur).

```json
{
  "enrollmentId": "00000000-0000-0000-0000-000000000000",
  "attendanceDate": "2026-10-12",
  "session": "MORNING",
  "status": "LATE",
  "lateMinutes": 15,
  "justified": false,
  "justification": null
}
```

Pour une absence justifiée, utiliser `status: "ABSENT"`, `justified: true` et renseigner `justification`. Pour un élève présent, utiliser `status: "PRESENT"`, sans durée de retard ni justification.

La clé unique inscription/date/séance empêche les doublons. Un nouvel enregistrement sur la même clé corrige la valeur précédente ; chaque saisie ou correction est auditée. La saisie est autorisée uniquement pour une inscription active et une année scolaire ouverte, et la date doit appartenir à l'année scolaire.

### Historique individuel

`GET /api/school-life/students/{enrollmentId}/attendance`

Permission : `ATTENDANCE_READ`. Les enseignants sont limités aux classes où ils disposent d'une affectation active. Le Surveillant général dispose du périmètre de l'établissement.

## Incidents et suivi disciplinaire

Types disponibles :
- `OBSERVATION) : observation consignée ;
- `WARNING) : avertissement ;
- `TEMPORARY_EXCLUSION) : mesure temporaire avec dates de début et de fin obligatoires ;
- `OTHER) : autre incident ou mesure documentée.

Le système ne crée pas de sanction automatique à partir du nombre d'absences ou de retards. La qualification et la mesure relèvent du Surveillant général et de la direction, selon le règlement intérieur de l'établissement. Une exclusion définitive n'est pas proposée comme type de sanction dans cette API.

### Consulter les incidents d'une classe

`GET /api/school-life/classes/{schoolClassId}/discipline-incidents?academicYearId={uuid}`

Permission : `DISCIPLINE_READ` (Surveillant général, Censeur, Proviseur et Administrateur).

### Consigner un incident

`POST /api/school-life/discipline-incidents`

Permission : `DISCIPLINE_MANAGE) (Surveillant général et Administrateur).

```json
{
  "enrollmentId": "00000000-0000-0000-0000-000000000000",
  "incidentDate": "2026-10-12",
  "incidentType": "WARNING",
  "description": "Description factuelle de l'incident.",
  "measureTaken": "Entretien et rappel du règlement intérieur.",
  "startDate": null,
  "endDate": null,
  "guardianNotified": true,
  "guardianNotificationNote": "Responsable légal informé par téléphone."
}
```

Pour `TEMPORARY_EXCLUSION), les dates `startDate` et `endDate` sont obligatoires. Si `guardianNotified` vaut `true), le canal ou le contenu de l'information doit être précisé.

### Examen ou annulation par la direction

`PATCH /api/school-life/discipline-incidents/{id}/review`

Permission : `DISCIPLINE_REVIEW` (Proviseur et Administrateur).

```json
{ "status": "REVIEWED", "comment": "Incident examiné par la direction." }
```

Le statut peut être `REVIEWED` ou `CANCELLED`. Un incident examiné ou annulé est verrouillé. Il ne peut pas être supprimé ; une procédure de rectification auditée sera nécessaire en cas d'erreur après examen.

## Répartition des droits

- **Surveillant général** : saisie et correction des présences, consignation des incidents, consultation du suivi disciplinaire.
- **Enseignant** : consultation des présences de ses classes affectées uniquement ; aucune modification des registres.
- **Censeur** : consultation des présences et des incidents.
- **Proviseur** : supervision, consultation, examen ou annulation des incidents.
- **Administrateur** : tous les droits.
- **Secrétaire, Économe et Promoteur** : aucun accès nominatif à ces données par défaut.

Les modifications de présence et les opérations disciplinaires sont enregistrées dans `audit_log`. Les tables ne permettent pas la suppression physique des événements disciplinaires.


## Espace de travail « Vie scolaire » (interface)

L'interface React `AttendancePage` regroupe le registre quotidien des présences et le suivi disciplinaire :
- sélection de la classe, de la date et de la séance (matin/après-midi) ;
- affichage de tous les élèves actifs, en distinguant les présences non renseignées ;
- saisie ou correction individuelle du statut présent/absent/en retard, avec durée du retard et justification éventuelle ;
- indicateurs de présents, absents, retards et lignes non renseignées ;
- consultation des incidents par classe, saisie par le Surveillant général et examen/annulation par la direction selon les permissions ;
- dates obligatoires à l'écran pour une exclusion temporaire et justification obligatoire lorsque le responsable légal est déclaré informé.

La saisie est désactivée dans l'interface lorsque l'année scolaire est clôturée ; les données restent consultables. Chaque présence est enregistrée individuellement, car l'API ne propose pas de route de saisie en lot. L'interface ne génère aucune sanction automatique.
