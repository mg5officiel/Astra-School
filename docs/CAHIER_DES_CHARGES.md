# Cahier des charges — Astra-School

## 1. Contexte et périmètre

Astra-School est une application de gestion destinée à **un seul lycée privé d'enseignement secondaire général au Mali**. La première version est en français, mais son organisation doit permettre l'ajout ultérieur d'autres langues.

Le logiciel fonctionne sur le réseau local de l'établissement, sans dépendance à Internet pour les opérations courantes. Un serveur local central héberge l'API, la base PostgreSQL et les fichiers. Les postes clients utilisent un navigateur sur le même réseau.

## 2. Principes métier

- Une seule entité établissement : aucune gestion multi-école ou multi-tenant.
- Les années scolaires, classes, séries, matières, coefficients et périodes sont configurables.
- Les règles officielles de calcul des moyennes sont appliquées par défaut. Le Proviseur peut configurer les pondérations et paramètres pour l'année scolaire, avant toute publication.
- Les données historiques scolaires et financières sont conservées et auditées.
- Les documents générés doivent rester consultables même si les paramètres changent ensuite.

## 3. Modules fonctionnels

1. Authentification, utilisateurs, rôles et permissions.
2. Paramètres de l'établissement et identité documentaire.
3. Années scolaires, niveaux, classes, séries, matières et périodes.
4. Élèves, responsables légaux, inscriptions et historique.
5. Personnel, enseignants et affectations.
6. Présences, absences, retards et discipline.
7. Évaluations, notes, moyennes et bulletins.
8. Frais, encaissements, reçus et suivi des soldes.
9. États, impressions, sauvegardes et journal d'audit.

## 4. Règles financières confirmées

Le statut de l'élève détermine les frais de scolarité :

| Frais | Élève régulier | Élève non régulier |
|---|---:|---:|
| Scolarité | Non applicable | Applicable |
| Tenue scolaire | Applicable | Applicable |
| Masse de garantie | Applicable | Applicable |

Les montants sont paramétrables par année scolaire. Le système doit permettre les paiements partiels, les échéances, les soldes, les reçus numérotés et l'annulation tracée d'une opération. Une opération financière validée ne doit pas être supprimée silencieusement.

## 5. Informations de l'établissement

Un écran d'administration permet de configurer les données utilisées sur l'en-tête des bulletins et documents : nom officiel, logo, devise, adresse, téléphone, e-mail, Académie d'Enseignement, Centre d'Animation Pédagogique, année scolaire et autres mentions utiles.

Les champs non renseignés restent masqués sur le document. Le logo et les ressources sont stockés localement. Chaque bulletin finalisé conserve un **instantané des informations d'en-tête** utilisées lors de sa génération : une modification ultérieure des paramètres ne modifie pas les anciens bulletins.

## 6. Expérience utilisateur

Chaque écran métier doit gérer explicitement :
- chargement (indicateur ou squelette) ;
- succès (confirmation claire) ;
- erreur (message compréhensible, données saisies préservées et possibilité de réessayer) ;
- état vide (explication et action pertinente).

L'interface doit être utilisable par du personnel non technique. Elle propose au minimum les thèmes clair et sombre, avec préférence persistée localement. Les polices, icônes et ressources nécessaires sont embarquées ou servies localement, sans CDN externe.

## 7. Fonctionnement hors ligne

Le mode retenu est un fonctionnement **hors Internet sur réseau local** avec serveur central. Le serveur local est la source de vérité. Un poste client ne doit pas accepter de fausses écritures locales lorsqu'il ne peut pas joindre l'API ou la base.

Si le serveur ou le réseau local est indisponible, l'interface affiche clairement l'indisponibilité et permet de réessayer. La disponibilité de l'application sur chaque poste dépend du serveur local et du LAN ; un simple cache PWA ne rend pas la base PostgreSQL disponible hors réseau.

## 8. Sécurité et exploitation

- Authentification locale et mots de passe hachés.
- Permissions contrôlées par le backend, pas uniquement par l'interface.
- Journal d'audit pour les opérations sensibles.
- Validation côté client et côté serveur.
- Sauvegardes automatiques locales, copie séparée et tests réguliers de restauration.
- Aucun secret, mot de passe ou fichier .env réel dans Git.
- Accès réseau limité au LAN de l'établissement.

## 9. Périmètre de la première livraison

La première étape technique pose le socle : architecture, configuration, base de données et migrations, gestion des erreurs, authentification et autorisations. Les modules métier sont livrés progressivement et testés avant d'être déclarés opérationnels.


## 10. Règles de notation et bulletins du lycée

Le logiciel applique par défaut les règles de calcul de l'article 6 de l'arrêté n°94-9439/MESSRS-CAB du 30 septembre 1994, publié au Journal officiel du Mali du 15 janvier 1995.

- Moyenne de classe : moyenne des notes de contrôle continu validées du trimestre.
- Moyenne trimestrielle par discipline : ((moyenne de classe × 1) + (note de composition × 2)) / 3.
- Moyenne générale trimestrielle : moyenne pondérée des moyennes par discipline selon les coefficients des matières.
- Les coefficients des matières sont définis pour la classe et l'année scolaire.
- Le Proviseur peut configurer les pondérations, le barème, l'arrondi et le traitement des matières incomplètes. Les valeurs utilisées sont figées dans les bulletins publiés.

Le calendrier prévoit normalement trois trimestres. En cas de perturbations, le bulletin annuel utilise uniquement les moyennes trimestrielles réellement disponibles et publiées. La moyenne annuelle est la somme de ces moyennes divisée par leur nombre réel. Un trimestre absent n'est jamais assimilé à zéro et le diviseur n'est pas forcé à trois.

Le bulletin annuel n'est publié qu'après clôture de l'année scolaire et conserve la liste des trimestres pris en compte, la moyenne calculée et l'instantané de l'en-tête de l'établissement.


## Classements et décisions de fin d'année

Les classements sont établis par classe à partir des bulletins annuels publiés uniquement, avec rang partagé en cas d'égalité. Les appréciations sont configurables par le Proviseur. Les propositions de passage, redoublement ou transmission d'une proposition d'exclusion sont soumises à la délibération du conseil de classe et à la validation de la direction. Le système ne prononce pas d'exclusion définitive.


## Emplois du temps et organisation des salles

Le Censeur organise les emplois du temps hebdomadaires des classes et les affectations de salles à partir des affectations pédagogiques. Le système doit empêcher qu'une classe, un enseignant ou une salle soit utilisé dans deux cours qui se chevauchent. Les jours planifiables vont du lundi au samedi ; les horaires et salles restent configurables. Les brouillons sont préparés avant publication. Une séance publiée ne se modifie pas silencieusement : elle est annulée avec un motif, puis remplacée par une nouvelle séance. Les enseignants consultent uniquement leurs cours publiés.


## Organisation des compositions et examens blancs

Le Censeur doit pouvoir planifier les compositions trimestrielles et examens blancs à partir des évaluations pédagogiques existantes. Chaque séance précise la salle, les horaires, les consignes et les surveillants. La liste des candidats est produite depuis les inscriptions actives de la classe. Le système contrôle la capacité des salles et interdit les chevauchements pour une classe, une salle ou un surveillant. Le Surveillant général réalise l'émargement (présent, absent, retard, absence excusée) uniquement sur les séances qui lui sont attribuées. La publication rend la séance consultable ; la clôture exige que tous les candidats aient un statut d'émargement. Les notes demeurent dans le module de notes.
