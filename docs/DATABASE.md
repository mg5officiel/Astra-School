# Modèle de données — Astra-School

## Migrations

Les migrations sont exécutées automatiquement par Flyway au démarrage du backend.

- `V1__school_core.sql` : établissement, années scolaires, niveaux, séries, matières, classes, élèves, responsables et inscriptions.
- `V2__finance_and_payments.sql` : types de frais, barèmes, charges individuelles, paiements, affectations, reçus et annulations.
- `V3__users_roles_and_audit.sql` : utilisateurs, rôles, permissions, sessions de renouvellement et journal d'audit.
- `V4__finance_user_references.sql` : rattachement des encaissements, reçus et annulations aux utilisateurs.
- `V5__case_insensitive_usernames.sql` : unicité des noms d'utilisateur sans distinction majuscules/minuscules.
- `V6__business_role_permissions.sql` : permissions complémentaires et attribution initiale aux rôles métier.
- `V7__pedagogical_foundation.sql` : périodes scolaires, affectations enseignants/classes/matières, coefficients, évaluations et notes.
- `V8__pedagogical_integrity_hardening.sql` : non-chevauchement des périodes, stabilité des affectations et protections supplémentaires des évaluations et notes.
- `V9__grade_review_metadata.sql` : conservation de l'identité du réviseur lorsqu'une note est rejetée.
- `V10__academic_year_permissions.sql` : droits de gestion des années et cohérence entre leur statut et leur indicateur actif.
- `V11__protect_used_coefficients.sql` : verrouillage des coefficients dès qu'ils ont servi à enregistrer des notes.\n- `V12__grading_policy_and_report_cards.sql` : règles de calcul par année, publication des bulletins et protection de leur immutabilité.

Le schéma est conçu pour PostgreSQL 16 ou supérieur.

## Règles garanties par le schéma

- Une seule fiche d'établissement est autorisée (identifiant technique fixe à 1).
- Une seule année scolaire peut être active à la fois.
- Une inscription ne peut pointer que vers une classe de la même année scolaire.
- Un élève ne peut avoir qu'une inscription par année scolaire.
- Les frais de scolarité ne peuvent être affectés qu'à une inscription dont le statut est `NON_REGULIER`.
- Les frais de tenue scolaire et de masse de garantie peuvent être affectés aux deux statuts.
- Un barème de frais doit correspondre à l'année scolaire de l'inscription et, s'il est ciblé, à son niveau.
- Les affectations de paiements ne peuvent pas dépasser le montant encaissé ni le montant de la charge.

## Paramétrage des frais

Les types de frais de départ sont insérés par la migration :
- `SCOLARITE`
- `TENUE_SCOLAIRE`
- `MASSE_GARANTIE`

Les montants ne sont volontairement pas codés en dur. Ils sont définis dans `fee_schedule` pour chaque année scolaire, avec possibilité de barème par niveau.

Le service métier devra créer les charges d'un élève à partir de son inscription et des barèmes applicables. La base de données applique en plus les garde-fous de cohérence sur le statut de l'élève.

## Paramètres des bulletins

La table `establishment_profile` stocke l'identité de l'établissement. Les champs optionnels doivent être omis de l'en-tête s'ils ne sont pas renseignés. Le logo est référencé par un chemin de stockage local, jamais par une URL distante.

Lorsqu'un bulletin est finalisé, le service devra enregistrer un instantané JSON des paramètres d'en-tête utilisés. Ainsi, une modification ultérieure de l'adresse, du logo ou du nom ne changera pas les bulletins déjà édités.

## Démarrage local

À la racine du dépôt :

```bash
docker compose up -d database
```

Puis, dans `backend`, configurer les variables `DB_URL`, `DB_USERNAME` et `DB_PASSWORD`, puis démarrer l'API avec Maven.

Ne pas utiliser les mots de passe d'exemple en production. Les identifiants définitifs doivent être configurés sur le serveur local et ne doivent jamais être commités.

## Année scolaire et historique

Les classes sont propres à une année scolaire et chaque inscription relie un élève à une classe de la même année. Les paiements et frais sont rattachés à l'inscription, donc à son année. La fiche élève contient les informations d'identité durables ; son parcours annuel est conservé dans `enrollment`. Les futurs modules de notes, présences, emplois du temps, examens, dépenses et paie devront porter une référence explicite à `academic_year` (directement ou via une inscription/affectation elle-même liée à l'année). Ils ne devront jamais réutiliser ou écraser les données de l'année précédente.

**État actuel :** les tables des notes, présences, emplois du temps, examens, dépenses et paie ne sont pas encore créées. Leur rattachement annuel est une exigence d'architecture à appliquer lors de leur implémentation, pas une fonctionnalité déjà livrée.


## Fondations du module pédagogique (V7)

La migration V7 crée les structures annuelles suivantes :

- `school_period` : périodes configurables par année (trimestre, semestre ou période personnalisée), sans imposer un découpage national non confirmé.
- `teacher_assignment` : affectation d'un compte ayant le rôle `ENSEIGNANT` à une classe, une matière et une année.
- `class_subject_coefficient` : coefficient d'une matière pour une classe et une année précises.
- `assessment` : interrogation, devoir, composition, examen blanc ou évaluation personnalisée ; le barème et le coefficient sont configurables.
- `student_grade` : note d'un élève inscrit dans la classe de l'évaluation, avec traçabilité de saisie et de validation.

Les contraintes SQL empêchent notamment :
- une affectation enseignant/classe incohérente avec l'année scolaire ;
- l'affectation d'un compte qui ne possède pas le rôle `ENSEIGNANT` ;
- une évaluation dont l'affectation et la période ne relèvent pas de la même année ;
- la saisie d'une note pour un élève qui n'est pas inscrit dans la classe concernée ;
- une note supérieure au barème de l'évaluation ;
- la saisie lorsque l'évaluation, la période ou l'année scolaire n'est pas ouverte ;
- la modification directe d'une note déjà validée.

Les barèmes, coefficients, types d'évaluation et périodes restent configurables. Aucun calcul de moyenne générale, pondération trimestrielle ou règle de passage n'est codé en dur à ce stade : ces règles devront être confirmées auprès de l'établissement et des textes applicables avant le développement des bulletins.

**État de réalisation :** le schéma de données pédagogique et les API REST de gestion des périodes, des affectations enseignants, des coefficients, des évaluations et de saisie/revue des notes sont disponibles. Les écrans de gestion, les calculs de moyennes, la validation finale des résultats et les bulletins restent à développer.


## Gestion des coefficients

La table `class_subject_coefficient` conserve un coefficient distinct pour chaque matière, classe et année scolaire. Le coefficient est configurable par le Censeur ; les enseignants et la Secrétaire peuvent consulter les coefficients selon leurs droits.

Une fois qu'une note a été enregistrée dans une évaluation de la matière concernée, le coefficient ne peut plus être modifié ni désactivé. Les coefficients d'une année clôturée sont également immuables. Cette règle évite de recalculer rétroactivement les résultats d'élèves.


## Moyennes et bulletins (V12)

`grading_policy` stocke, par année scolaire, le barème de référence, la précision et le mode d'arrondi, le traitement des matières sans note et le nombre minimal de matières à calculer. Une année ne peut plus être reparamétrée après publication d'un bulletin ; une année clôturée est également verrouillée.

Le calcul actuellement livré est volontairement explicite :
1. chaque note validée est ramenée au barème de référence (`score / max_score × gradeScale`) ;
2. la moyenne d'une matière est pondérée par les coefficients des évaluations ;
3. la moyenne générale est pondérée par les coefficients des matières actives de la classe ;
4. les notes non validées bloquent la publication.

Aucune règle de composition double, moyenne semestrielle/trimestrielle, moyenne annuelle, classement, décision de passage ou mention n'est automatiquement appliquée. Ces règles doivent être paramétrées/confirmées avant leur activation, notamment parce que les textes historiques consultés ne suffisent pas à établir seuls la réglementation actuelle de chaque classe.

`report_card` conserve la moyenne générale, le barème, l'identité du validateur et deux instantanés JSON : l'en-tête de l'établissement et le contenu détaillé du bulletin. La base refuse la publication si la période n'est pas clôturée ou si une note de l'élève dans cette période n'est pas validée. Un bulletin publié ne peut être ni modifié ni supprimé par les opérations SQL ordinaires.


## Règles officielles de notation et bulletins annuels (V13)

La migration `V13__official_default_grading_and_annual_bulletins.sql` :
- ajoute les pondérations configurables de la moyenne de classe et de la composition ;
- précharge les règles officielles par défaut pour les années existantes et les nouvelles années ;
- fixe par défaut le poids 1 pour la moyenne de classe et le poids 2 pour la composition ;
- autorise le Proviseur à configurer ces paramètres ;
- ajoute `annual_report_card`, qui conserve le bulletin annuel et son instantané ;
- impose une année clôturée et au moins un bulletin trimestriel publié pour la publication annuelle ;
- rend les bulletins annuels publiés immuables.

Le calcul annuel utilise uniquement les bulletins trimestriels publiés disponibles : un ou deux trimestres peuvent suffire si l'année a été perturbée. Le diviseur est le nombre réel de bulletins disponibles, jamais trois par défaut. Les trimestres absents ne sont pas assimilés à des zéros.


## Migration V14 — classements et décisions annuelles

V14 ajoute :
- `annual_decision_policy` : seuils de passage/redoublement et appréciations par année scolaire et niveau ;
- `annual_student_decision` : proposition du conseil, statut de validation/transmission, commentaires et acteurs horodatés ;
- permissions de consultation des résultats, proposition, validation et paramétrage.

Le classement est calculé à partir des seuls bulletins annuels publiés. Les décisions sont liées au bulletin annuel et à l'inscription de la même année. Une décision approuvée ou transmise est verrouillée. Une proposition d'exclusion ne peut pas être approuvée par l'établissement.


## Migration V15 — présences et discipline

V15 ajoute :
- `attendance_record` : statut par inscription, date et séance (matin/après-midi), durée de retard, justification et auteur ;
- `discipline_incident` : observations, avertissements, exclusions temporaires datées et autres incidents, avec examen ou annulation ;
- les permissions de consultation, saisie et examen du suivi disciplinaire.

Les présences ne peuvent être enregistrées que pour une inscription active, dans les dates de l'année scolaire et pendant une année ouverte. Les incidents sont rattachés à une inscription annuelle et ne sont jamais supprimés physiquement après leur consignation. Les opérations effectuées via l'API sont tracées dans `audit_log`.


## Migration V16 — salles et emplois du temps

V16 ajoute :
- `timetable_room` : salles physiques, code unique, capacité facultative et état actif ;
- `timetable_entry` : créneaux hebdomadaires rattachés à une affectation pédagogique, donc à une classe, une matière, un enseignant et une année ;
- `SCHEDULE_READ` pour la consultation avec périmètre par rôle.

Un créneau est en brouillon, publié ou annulé. Les conflits de classe, d'enseignant et de salle sont vérifiés par trigger PostgreSQL avec verrous transactionnels. Les créneaux publiés ne peuvent pas être modifiés ; ils doivent être annulés avec motif. Les événements sont conservés et audités.


## Migrations V17–V18 — compositions et examens blancs

V17 ajoute :
- `exam_session` : séance liée à une évaluation `COMPOSITION` ou `EXAMEN_BLANC`, avec salle, date, horaires, consignes, statut et traces de publication/clôture/annulation ;
- `exam_session_supervisor` : surveillants désignés ;
- `exam_candidate` : liste des candidats issue des inscriptions actives et état d'émargement.

Les contrôles en base vérifient le type d'évaluation, la cohérence des dates et périodes, la capacité de salle, les chevauchements de classe et de salle, l'éligibilité des surveillants et l'appartenance des candidats à la classe/année. V18 empêche qu'un même surveillant soit affecté à deux épreuves simultanées, y compris en cas d'écritures concurrentes. Les listes et les émargements sont conservés ; une séance terminée ou annulée est verrouillée.
