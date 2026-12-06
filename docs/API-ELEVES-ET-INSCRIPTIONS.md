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
