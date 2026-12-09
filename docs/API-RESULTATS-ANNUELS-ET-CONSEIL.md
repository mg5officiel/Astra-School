# Résultats annuels, classements et conseil de classe

Ce module complète les bulletins annuels publiés. Il ne calcule pas de moyenne à partir de notes non validées et ne remplace pas la délibération du conseil de classe.

## Principes métier

- Le classement est établi par classe et année scolaire à partir des seuls bulletins annuels publiés.
- Le rang utilise la fonction SQL `RANK()` : deux élèves ayant la même moyenne partagent le même rang.
- Les appréciations sont calculées sur une base normalisée de 20/20. Les seuils sont des valeurs initiales de l'établissement, configurables par le Proviseur ; ils ne sont pas présentés comme des seuils réglementaires nationaux.
- Les seuils de passage/redoublement/exclusion sont paramétrables par année et niveau. Les valeurs initiales sont 10/20 pour le passage et 7/20 pour le seuil minimal de redoublement, conformément aux articles 7 à 11 de l'arrêté n°94-9439/MESSRS-CAB publié au Journal officiel du Mali.
- En 10e et 11e, la recommandation initiale est PASS à partir de 10/20, REPEAT entre 7/20 inclus et 10/20 exclu, et EXCLUSION_PROPOSED sous 7/20.
- En 12e, une moyenne d'au moins 10/20 ne crée pas de « passage » automatique : la proposition reste PENDING_COUNCIL. Entre 7/20 et 10/20, une proposition de redoublement est suggérée ; sous 7/20, une proposition d'exclusion peut être transmise.
- Pour les autres niveaux, le système laisse la décision au conseil de classe sans seuil automatique.
- Une proposition EXCLUSION_PROPOSED n'est jamais une exclusion définitive. L'établissement peut la transmettre à l'autorité compétente ; la décision définitive relève de l'autorité ministérielle.
- Le contrôle automatique utilise les décisions de redoublement approuvées dans Astra-School et les redoublements antérieurs déclarés pour les établissements précédents. Le Secrétariat doit saisir les redoublements externes, puis confirmer que les pièces scolaires ont été examinées. Tant que cette vérification n'est pas confirmée, le Proviseur ne peut pas approuver un redoublement. L'ajout ou l'annulation d'une entrée rouvre la vérification. Le conseil et le Proviseur restent responsables de l'examen des pièces justificatives et de l'exhaustivité du dossier.

## Paramétrage des seuils et appréciations

### Consulter

`GET /api/pedagogy/annual-decision-policy?academicYearId={uuid}&classLevelId={uuid}`

Permission : `ANNUAL_RESULT_READ`.

### Modifier

`PUT /api/pedagogy/annual-decision-policy`

Permission : `ANNUAL_DECISION_POLICY_MANAGE` (Proviseur et Administrateur).

Exemple :

```json
{
  "academicYearId": "00000000-0000-0000-0000-000000000000",
  "classLevelId": "00000000-0000-0000-0000-000000000000",
  "passThreshold": 10,
  "repeatMinimum": 7,
  "appreciationVeryGood": 16,
  "appreciationGood": 14,
  "appreciationFairlyGood": 12,
  "appreciationPassable": 10,
  "appreciationWeak": 7,
  "maxTotalRepeats": 2,
  "maxRepeatsSameLevel": 1
}
```

Le paramétrage est initialisé pour chaque niveau de classe et chaque année scolaire. Il est verrouillé après publication d'un bulletin annuel pour le niveau concerné ou après clôture de l'année.

Les limites de redoublement sont également configurables par année et niveau :
- `maxTotalRepeats` : nombre maximal de redoublements approuvés sur le parcours de l'élève (valeur initiale : 2).
- `maxRepeatsSameLevel` : nombre maximal de redoublements approuvés dans un même niveau (valeur initiale : 1, afin d'empêcher un triplement).

Les valeurs doivent être comprises entre 0 et 10 et la limite par niveau ne peut pas dépasser la limite totale. À l'approbation d'une proposition REPEAT, le backend verrouille temporairement le dossier de l'élève, compte ses décisions REPEAT déjà approuvées, puis refuse l'approbation si l'une des limites est atteinte. Les propositions rejetées, en attente ou transmises à l'autorité ne sont pas comptées comme redoublements approuvés.

## Classement annuel

`GET /api/pedagogy/annual-results?academicYearId={uuid}&schoolClassId={uuid}`

Permission : `ANNUAL_RESULT_READ`.

Chaque ligne retourne le rang, l'identité de l'élève, la moyenne annuelle, la moyenne normalisée sur 20, l'appréciation et l'état éventuel de la décision du conseil. Les élèves sans bulletin annuel publié ne sont pas inclus dans le classement.

## Prévisualiser une proposition de décision

`GET /api/pedagogy/annual-decisions/preview?enrollmentId={uuid}`

Permission : `ANNUAL_RESULT_READ`.

La réponse retourne le bulletin annuel utilisé, la moyenne normalisée, les seuils applicables et une recommandation. Cette recommandation est une aide à la délibération, pas une décision automatique.

## Enregistrer la proposition du conseil

`POST /api/pedagogy/annual-decisions?enrollmentId={uuid}`

Permission : `ANNUAL_DECISION_PROPOSE` (Censeur, Proviseur et Administrateur).

```json
{
  "outcome": "PASS",
  "councilComment": "Résultats satisfaisants ; passage proposé par le conseil."
}
```

Valeurs possibles de `outcome` : `PASS`, `REPEAT`, `EXCLUSION_PROPOSED`, `PENDING_COUNCIL`.

La proposition est rattachée à l'inscription et au bulletin annuel publié. Une proposition déjà approuvée ou transmise ne peut pas être remplacée.

## Décision de la direction

`PATCH /api/pedagogy/annual-decisions/{id}/review`

Permission : `ANNUAL_DECISION_REVIEW` (Proviseur et Administrateur).

Approuver un passage ou un redoublement :

```json
{ "status": "APPROVED", "comment": "Décision validée après délibération." }
```

Rejeter une proposition :

```json
{ "status": "REJECTED", "comment": "Motif du rejet ou demande de réexamen." }
```

Transmettre une proposition d'exclusion :

```json
{ "status": "SUBMITTED_TO_AUTHORITY", "comment": "Dossier transmis à l'autorité compétente." }
```

Une exclusion proposée ne peut jamais être marquée APPROVED par l'établissement. Les décisions approuvées ou transmises sont verrouillées et tracées dans `audit_log`.

## Permissions

- Promoteur et Secrétaire : consultation des résultats annuels.
- Censeur : consultation et préparation des propositions du conseil.
- Proviseur : consultation, configuration des seuils, préparation et validation/transmission des décisions.
- Administrateur : droits complets.
- Les rôles sans permission explicite ne peuvent pas consulter ou modifier ces données.

## Références réglementaires et prudence d'application

L'arrêté n°94-9439/MESSRS-CAB du 30 septembre 1994, publié au Journal officiel du 15 janvier 1995, comporte notamment les règles de passage en 10e et 11e (article 7), de redoublement (articles 8 et 9), d'interdiction du triplement (article 10) et d'exclusion (articles 11 et 15). Le système conserve la validation humaine et la compétence de l'autorité compétente pour toute exclusion définitive.

La vérification du nombre de redoublements antérieurs et des éventuelles décisions particulières (discipline, abandon, épuisement de scolarité, transfert ou orientation) reste une vérification du dossier par le conseil et la direction ; elle ne doit pas être déduite de la seule moyenne annuelle.


## Espace de travail « Conseils de classe »

L'interface propose un espace dédié aux délibérations annuelles, accessible aux profils disposant de `ANNUAL_RESULT_READ` et d'un droit de consultation des classes (`ENROLLMENT_READ`, `TEACHER_ASSIGNMENT_READ` ou `CLASS_MANAGE`). Elle consomme les routes existantes de classement, de prévisualisation, de proposition et de revue.

Le parcours est le suivant :

1. Sélectionner une classe de l'année scolaire.
2. Consulter le classement établi à partir des bulletins annuels publiés ; les ex æquo partagent le même rang.
3. Ouvrir le dossier d'un élève pour afficher sa moyenne normalisée, les seuils applicables et la recommandation du moteur de règles.
4. Le Censeur prépare la proposition du conseil avec une motivation écrite (`ANNUAL_DECISION_PROPOSE`).
5. Le Proviseur examine la proposition et l'approuve, la rejette ou transmet une proposition d'exclusion à l'autorité compétente (`ANNUAL_DECISION_REVIEW`).

Une proposition `PENDING_COUNCIL` doit d'abord être remplacée par une décision explicite du conseil ; elle ne peut pas être approuvée directement. Une proposition d'exclusion ne peut être qu'acceptée pour transmission à l'autorité ou rejetée : l'établissement ne peut pas prononcer lui-même une exclusion définitive. Les commentaires de proposition et de revue sont obligatoires et conservés dans l'audit métier.

L'interface ne crée pas encore de procès-verbal, de convocation ou de document imprimable. Ces documents restent dans le module documentaire différé. Le contrôle des redoublements déjà approuvés dans Astra-School et des redoublements antérieurs déclarés depuis un établissement précédent est automatisé au moment de la validation par le Proviseur. La vérification documentaire et la saisie de l'historique externe restent des responsabilités administratives.
