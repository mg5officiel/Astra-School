# Audit fonctionnel des interfaces et des rôles

## Périmètre

Audit de cohérence entre les interfaces React, les routes REST Spring Boot, les méthodes HTTP, les corps JSON, les DTO de requête/réponse et les permissions `@PreAuthorize`.

Interfaces examinées :

- `App.tsx` : session, navigation, années scolaires et finances ;
- `StudentsPage.tsx` : élèves, inscriptions, responsables légaux, historique et départs ;
- `PedagogyPage.tsx` : classes, matières, affectations et coefficients ;
- `GradebookPage.tsx` : périodes, évaluations, saisie/validation des notes et aperçus de bulletins ;
- `ClassCouncilPage.tsx` : résultats annuels, propositions, décisions et limites de redoublement ;
- `AttendancePage.tsx` : présences et discipline ;
- `TimetableExamPage.tsx` : emplois du temps, salles, compositions, examens blancs et émargement ;
- `AdminPage.tsx` : profil de l'établissement, années scolaires, comptes et rôles.

## Corrections réalisées

### 1. Émargement des candidats aux examens

- Route backend : `PUT /api/pedagogy/exams/sessions/{sessionId}/candidates/{enrollmentId}/attendance`.
- L'interface envoyait auparavant `POST`.
- Correction : l'action d'émargement envoie maintenant `PUT`. Les autres actions de publication, clôture et annulation conservent leurs méthodes `POST`.

### 2. Consultation des bulletins par les enseignants

- Le backend interdit explicitement l'aperçu des bulletins complets au rôle `ENSEIGNANT`.
- L'interface affichait pourtant l'onglet « Aperçu des bulletins » à partir de la seule permission `REPORT_CARD_READ`.
- Correction : le composant reçoit désormais les rôles de la session et masque cet onglet aux comptes portant le rôle `ENSEIGNANT`. Les autres fonctions de saisie et de consultation des notes restent disponibles selon les permissions.

### 3. Protection de l'annuaire général des élèves

- Le rôle `ENSEIGNANT` héritait de `STUDENT_READ` et `ENROLLMENT_READ`, ce qui permettait de consulter l'annuaire général, les inscriptions et les dossiers associés.
- La migration Flyway V32 retire ces deux permissions du rôle `ENSEIGNANT`.
- L'enseignant conserve `TEACHER_ASSIGNMENT_READ`, `ASSESSMENT_READ`, `GRADE_READ` et `GRADE_ENTRY`. Les services filtrent les classes, évaluations, notes et présences par affectation active.
- L'interface masque aussi l'annuaire pour un compte enseignant seul, y compris lorsque sa session locale contient encore les anciennes permissions. Un compte multi-rôle conserve l'accès si un autre de ses rôles lui attribue réellement les permissions requises.
- Le test PostgreSQL des permissions vérifie désormais que l'enseignant ne possède pas ces deux droits globaux et conserve ses permissions pédagogiques.

### 4. Comptes cumulant les rôles Enseignant et Surveillant général

- La liste des classes utilisée par la vie scolaire et la consultation des emplois du temps ne doit pas rester limitée aux affectations d'enseignant lorsqu'un compte porte également le rôle `SURVEILLANT_GENERAL`.
- Les contrôles de périmètre de `PedagogyCatalogController` et `TimetableController` tiennent maintenant compte de cette exception, comme les contrôleurs de présence et d'examens.

## Cohérence des API vérifiée

Les appels des interfaces ont été rapprochés des mappings et DTO backend pour les modules ci-dessus : chemins, paramètres d'année/classe, méthodes HTTP et champs JSON. Les routes de gestion des élèves, des responsables légaux, des évaluations, des notes, des décisions annuelles, des présences, des emplois du temps, des examens, des comptes et des finances correspondent aux contrôleurs en place.

Les contrôles d'autorisation restent appliqués côté backend ; le masquage d'un bouton ou d'un onglet n'est jamais considéré comme une protection suffisante.

## Validation CI

- Frontend CI #82 : réussite, installation des dépendances, vérification TypeScript et build Vite.
- Backend CI #498 : réussite, validation Flyway jusqu'à V32, compilation Java 21 et **78 tests réussis, 0 échec, 0 erreur**.

## Limites de cet audit

- Il s'agit d'un audit de cohérence du code et des contrats API, complété par les compilations et tests automatisés CI.
- Il ne remplace pas une recette dans un établissement avec des comptes réels pour chaque rôle, des données de démonstration représentatives et plusieurs postes sur le réseau local.
- Aucun test navigateur de bout en bout n'est encore configuré pour parcourir toutes les interfaces et toutes les combinaisons de rôles.
- Le module des documents scolaires imprimables (procès-verbaux, convocations, attestations, certificats et bulletins PDF) reste volontairement différé.
- Le déploiement hors ligne, les sauvegardes/restaurations et les tests de reprise du serveur local restent des étapes distinctes avant mise en production.

## Historique

- Branche de travail : `feature/fondations-astra-school`.
- La branche `main` n'est pas modifiée par cet audit.
