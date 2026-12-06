# API — Élèves et inscriptions

Toutes les routes sont authentifiées et protégées par permissions.

## Élèves

### GET /api/students
Liste les dossiers élèves, triés alphabétiquement. Paramètre facultatif `search` : matricule, prénom ou nom. La réponse est limitée à 200 lignes.

### POST /api/students
Crée un dossier élève. Le matricule est généré côté serveur sous la forme `AS-AAAA-XXXXXX`.

Payload :
```json
{
  "firstName": "Aminata",
  "lastName": "Traoré",
  "dateOfBirth": "2010-05-12",
  "placeOfBirth": "Bamako",
  "gender": "F",
  "nationality": "Malienne",
  "address": "Bamako",
  "phone": "..."
}
```

## Inscriptions

### GET /api/enrollments
Filtres facultatifs : `academicYearId`, `schoolClassId`.

### POST /api/enrollments
Crée une inscription pour une année ouverte, un élève actif et une classe active de cette même année. Un élève ne peut avoir qu'une inscription par année scolaire. Le statut est `REGULIER` ou `NON_REGULIER`.

Payload :
```json
{
  "studentId": "UUID",
  "academicYearId": "UUID",
  "schoolClassId": "UUID",
  "studentStatus": "REGULIER",
  "enrollmentNumber": "INS-2026-0001",
  "enrollmentDate": "2026-10-01",
  "previousSchool": "Établissement précédent"
}
```

### POST /api/enrollments/{id}/transfer
Transfère une inscription active vers une classe active de la même année scolaire. Le motif est obligatoire. L'historique enregistre classe de départ, classe d'arrivée, motif, auteur et date.

Payload :
```json
{
  "targetClassId": "UUID",
  "reason": "Réaffectation validée par le Censeur"
}
```

### GET /api/enrollments/{id}/class-history
Retourne l'historique des changements de classe.

## Permissions

- `STUDENT_READ` : consulter les élèves.
- `STUDENT_CREATE` : créer un dossier élève.
- `ENROLLMENT_READ` : consulter les inscriptions et leur historique.
- `ENROLLMENT_MANAGE` : inscrire, réinscrire et transférer.

Les frais ne sont pas créés automatiquement par cette API. Ils restent gérés par les barèmes de l'année scolaire et les règles de facturation déjà en place : la scolarité ne concerne que les élèves non réguliers, tandis que la tenue et la masse de garantie concernent tous les élèves.


## Parents et tuteurs légaux

Un élève peut être associé à plusieurs responsables légaux. Le lien indique le lien de parenté, le responsable principal et la réception des notifications. Le même responsable peut être associé à plusieurs élèves.

### GET /api/students/{studentId}/guardians
Liste les responsables associés à l'élève.

### POST /api/students/{studentId}/guardians
Crée un responsable légal et l'associe à l'élève dans une seule transaction.

Payload :
```json
{
  "firstName": "Mariam",
  "lastName": "Traoré",
  "relationship": "Mère",
  "phone": "70...",
  "email": "parent@example.com",
  "address": "Bamako",
  "profession": "Commerçante",
  "primary": true,
  "receivesNotifications": true
}
```

Si `primary` vaut true, l'ancien responsable principal perd ce statut. Un seul responsable principal est autorisé par élève.

### PATCH /api/students/{studentId}/guardians/{guardianId}
Modifie les propriétés du lien : lien de parenté, responsable principal et réception des notifications.

Payload :
```json
{
  "relationship": "Père",
  "primary": true,
  "receivesNotifications": true
}
```

### DELETE /api/students/{studentId}/guardians/{guardianId}
Détache le responsable de cet élève. Le dossier du responsable légal n'est pas supprimé physiquement. L'opération est journalisée.

Permissions : lecture avec `STUDENT_READ`, création/modification/détachement avec `STUDENT_UPDATE`.
