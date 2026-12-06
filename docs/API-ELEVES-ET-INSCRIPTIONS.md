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
Crée une inscription initiale pour une année ouverte, un élève actif et une classe active de cette même année. L'inscription initiale ordinaire est réservée à la 10e année. Une admission en 11e ou 12e depuis un autre établissement est possible en renseignant `previousSchool`. Un élève ayant déjà un historique dans Astra-School ne peut pas utiliser cette route pour une nouvelle année : il doit passer par la procédure de progression annuelle. Un élève ne peut avoir qu'une inscription par année scolaire. Le statut est `REGULIER` ou `NON_REGULIER`.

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


## Mise à jour des dossiers et parcours scolaire

### PUT /api/students/{id}
Met à jour les informations personnelles de l'élève. Le matricule et l'identifiant restent inchangés.

### GET /api/students/{id}/academic-history
Retourne le parcours de l'élève, année par année, avec les classes, le statut d'inscription et les changements de classe horodatés.

## Profil des responsables légaux

### PUT /api/students/{studentId}/guardians/{guardianId}/profile
Met à jour les coordonnées communes du responsable (nom, prénom, téléphone, e-mail, adresse, profession). La modification exige que le responsable soit bien associé à l'élève indiqué.

Le lien de parenté reste une propriété de l'association élève-responsable : modifier ce lien pour un enfant ne change pas celui des autres enfants du même responsable.

## Annulation d'une inscription

### POST /api/enrollments/{id}/cancel
Annule une inscription active d'une année scolaire ouverte. Le motif est obligatoire et l'opération est conservée dans `enrollment_cancellation`, avec l'auteur et la date. Une inscription annulée n'est pas réactivable par une simple mise à jour.

## Passage en classe supérieure et redoublement

L'inscription initiale dans le lycée se fait en 10e année. Pour les élèves déjà scolarisés dans l'établissement, la rentrée suivante est gérée comme une progression annuelle, et non comme une nouvelle inscription.

### POST /api/enrollments/{id}/progression

Crée l'affectation de l'élève dans l'année scolaire suivante à partir de son inscription de l'année précédente. Le dossier élève et le matricule sont conservés.

Conditions obligatoires :
- l'année source doit être clôturée et l'inscription source encore active ;
- une décision annuelle liée à un bulletin annuel publié doit exister et être au statut `APPROVED` ;
- la décision doit être `PASS` ou `REPEAT` ;
- l'année cible doit être ouverte et la classe cible active ;
- `PASS` impose le niveau immédiatement supérieur ; `REPEAT` impose le même niveau ;
- un redoublement conserve la même série ; lors du passage de 11e en 12e, la série de destination est choisie explicitement selon l'orientation autorisée dans l'établissement ;
- la capacité maximale de la classe cible doit être respectée.

Payload :
```json
{
  "targetAcademicYearId": "UUID",
  "targetClassId": "UUID",
  "enrollmentNumber": "INS-2027-0001",
  "enrollmentDate": "2027-10-01"
}
```

L'inscription de l'année précédente passe au statut `COMPLETED`. La nouvelle affectation est créée dans une transaction. Une décision non approuvée, une proposition d'exclusion ou une décision en attente du conseil ne permet pas de créer la progression.

## Capacité des classes

Le champ `school_class.capacity` définit l'effectif maximal. Lorsqu'il est renseigné, la création d'une inscription, une progression annuelle ou un transfert vers cette classe verrouille la classe pendant le contrôle de l'effectif actif. Cela empêche deux opérations concurrentes de dépasser la capacité. Une capacité non renseignée signifie qu'aucune limite numérique n'a été configurée.

Les frais ne sont pas générés arbitrairement par ces opérations : les barèmes et règles financières de l'année concernée s'appliquent séparément.


## Départs définitifs et archivage

### POST /api/students/{id}/departure
Enregistre un départ définitif à partir d'une inscription active de l'année scolaire ouverte. L'inscription est clôturée et le statut du dossier élève est mis à jour.

Types acceptés :

- `EXTERNAL_TRANSFER` : transfert vers un autre établissement ; `destinationSchool` est obligatoire.
- `WITHDRAWAL` : abandon ou retrait définitif ; le motif est obligatoire.

Payload pour un transfert externe :
```json
{
  "type": "EXTERNAL_TRANSFER",
  "reason": "Départ de la famille vers une autre ville",
  "destinationSchool": "Lycée de destination",
  "effectiveDate": "2026-12-06"
}
```

Payload pour un retrait :
```json
{
  "type": "WITHDRAWAL",
  "reason": "Retrait demandé par le responsable légal",
  "effectiveDate": "2026-12-06"
}
```

Chaque événement conserve le motif, l'inscription concernée, l'établissement de destination si applicable, la date d'effet, l'auteur et la date d'enregistrement.

### POST /api/students/{id}/archive
Archive un dossier qui ne possède aucune inscription active. Le motif est obligatoire. L'archivage est réservé au Proviseur et à l'Administrateur ; il ne supprime ni le dossier ni les données scolaires et financières historiques.

Payload :
```json
{
  "reason": "Dossier inactif, parcours scolaire terminé"
}
```

### GET /api/students/{id}/lifecycle-events
Retourne les événements de départ et d'archivage du dossier, du plus récent au plus ancien.

Permissions :
- Départ définitif : `ENROLLMENT_MANAGE`.
- Consultation des événements : `STUDENT_READ`.
- Archivage : `STUDENT_ARCHIVE` (Proviseur et Administrateur).

Les statuts `TRANSFERRED`, `WITHDRAWN` et `ARCHIVED` ne peuvent pas être remis à `ACTIVE` par une simple modification du dossier. Une éventuelle réintégration doit faire l'objet d'une procédure administrative dédiée.



## Historique des redoublements antérieurs

Pour les élèves admis depuis un autre établissement, le dossier doit conserver les redoublements déjà effectués avant leur arrivée dans Astra-School. L'absence d'une entrée ne signifie pas automatiquement qu'il n'y a jamais eu de redoublement : le Secrétariat doit examiner les pièces scolaires et confirmer explicitement que l'historique est complet.

### GET /api/students/{id}/repeat-history

Retourne l'état de vérification, les entrées externes (y compris celles annulées) et le catalogue des niveaux de classe.

Permission : `STUDENT_READ`.

### POST /api/students/{id}/repeat-history

Ajoute un redoublement antérieur effectué dans un autre établissement.

Payload :
```json
{
  "classLevelId": "UUID",
  "schoolYearLabel": "2023-2024",
  "previousSchool": "Lycée précédent",
  "notes": "Redoublement confirmé par le bulletin annuel"
}
```

Permission : `STUDENT_REPEAT_HISTORY_MANAGE` (Secrétaire, Proviseur, Administrateur).

Toute nouvelle entrée rouvre automatiquement la vérification. Une même année et un même niveau ne peuvent pas être enregistrés deux fois comme redoublement actif pour le même élève.

### PUT /api/students/{id}/repeat-history/review

Confirme ou rouvre la vérification de l'historique. Une note justificative est obligatoire.

```json
{ "reviewed": true, "note": "Bulletins et certificat de scolarité antérieurs examinés." }
```

Permission : `STUDENT_REPEAT_HISTORY_MANAGE`.

### POST /api/students/{id}/repeat-history/{historyId}/void

Annule une entrée erronée sans la supprimer. Le motif est obligatoire. L'annulation rouvre automatiquement la vérification.

```json
{ "reason": "Entrée enregistrée sur la mauvaise année scolaire." }
```

Permission : `STUDENT_REPEAT_HISTORY_MANAGE`.

### Contrôle lors d'une approbation de redoublement

Avant d'approuver une proposition `REPEAT`, le backend exige que l'historique soit marqué comme vérifié. Il additionne les redoublements externes actifs et les décisions de redoublement déjà approuvées dans Astra-School, puis applique les limites configurées pour l'année et le niveau concernés. Les entrées annulées, les propositions en attente et les décisions rejetées ne sont pas comptabilisées.

L'ajout ou l'annulation d'une entrée remet l'historique à l'état « à vérifier ». Toutes les opérations sont auditées. La vérification humaine des pièces reste nécessaire : le système ne peut pas déduire seul l'exhaustivité d'un dossier externe.

## Consultation des classes pour l'interface d'inscription

### GET /api/school-classes?academicYearId={uuid}
Retourne les classes actives de l'année demandée, avec niveau, série, capacité configurée et effectif actuellement inscrit. Cette route est protégée par `ENROLLMENT_READ`. L'interface utilise ces données pour proposer uniquement des classes de l'année choisie et afficher les places occupées ; le serveur reste responsable du contrôle de capacité au moment de l'inscription ou du transfert.

### Tests d'intégration de la consultation des classes

La suite `SchoolClassQueryPostgresIntegrationTest` s'exécute sur PostgreSQL réel en CI, dans un schéma isolé. Elle vérifie :
- le filtrage par année scolaire et l'exclusion des classes inactives ;
- le tri par ordre pédagogique ;
- la conservation des classes sans série et sans capacité configurée ;
- le retour du code et du libellé de série lorsqu'ils existent ;
- le comptage des seules inscriptions actives ;
- l'obligation de fournir l'identifiant d'année et la protection par `ENROLLMENT_READ` ;
- l'attribution de cette permission aux profils opérationnels définis dans la matrice.
