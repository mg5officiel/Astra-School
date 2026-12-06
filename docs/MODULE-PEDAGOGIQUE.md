# Module pédagogique — modèle fonctionnel et données

## Objectif

Construire progressivement le module pédagogique d'un lycée privé d'enseignement secondaire général au Mali, avec conservation stricte de l'historique par année scolaire.

## Modèle de données livré en V7

| Table | Rôle |
|---|---|
| `school_period` | Périodes d'évaluation d'une année : trimestre, semestre ou période personnalisée |
| `teacher_assignment` | Affectation d'un enseignant à une classe et une matière pour une année |
| `class_subject_coefficient` | Coefficient de la matière dans une classe et une année |
| `assessment` | Interrogation, devoir, composition, examen blanc ou autre évaluation |
| `student_grade` | Note individuelle, avec auteur de saisie et validateur |

## Cycle de vie prévu

1. Le Censeur configure les périodes de l'année scolaire.
2. Le Censeur crée les affectations classe/matière/enseignant.
3. Le Censeur renseigne les coefficients des matières pour les classes concernées.
4. Les évaluations sont créées avec un type, une date, un barème et un coefficient.
5. La Secrétaire ou l'enseignant affecté saisit les notes.
6. Le Censeur contrôle les notes et les valide.
7. Les bulletins seront générés à partir des notes validées et des paramètres confirmés par l'établissement.

## Règles de sécurité et d'intégrité

- Une affectation est annuelle et ne peut relier qu'une classe de cette même année.
- Le compte affecté doit avoir le rôle ENSEIGNANT.
- Une évaluation doit utiliser une période et une affectation de la même année.
- Un élève doit avoir une inscription active dans la classe et l'année de l'évaluation.
- Une note ne peut pas dépasser le barème défini pour l'évaluation.
- La saisie n'est possible que si l'année, la période et l'évaluation sont ouvertes.
- Une note validée est verrouillée contre la modification directe.
- La Secrétaire saisit ; le Censeur valide. Le droit de saisie ne confère pas le droit de validation.
- Les futurs services doivent vérifier l'affectation de l'enseignant et ne pas se limiter à la présence de la permission générale.

## Points volontairement configurables

- Nombre et libellé des périodes.
- Types d'évaluation.
- Barème de chaque évaluation.
- Coefficient de chaque évaluation.
- Coefficient de chaque matière par classe et année.

Aucune formule de moyenne trimestrielle/annuelle, règle d'arrondi, note éliminatoire ou règle de passage n'est imposée dans cette migration. Ces éléments doivent être validés avec la direction de l'établissement et les prescriptions applicables avant leur implémentation.

## Ce qui reste à développer

- API REST et DTO de gestion des périodes, affectations, coefficients et évaluations.
- Saisie et modification contrôlée des notes avant validation.
- Workflow de soumission, rejet motivé, validation et journalisation des corrections.
- Calcul des moyennes par matière, période et année selon les règles confirmées.
- Génération des bulletins avec instantané des informations institutionnelles.
- Interfaces React avec états de chargement, succès, erreur et absence de données.
- Tests d'intégration couvrant les restrictions de classe, matière, période et année.
