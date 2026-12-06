# API — initialisation et administration des utilisateurs

Toutes les routes sont servies par l'API Spring Boot. Les exemples utilisent `http://localhost:8080` ; remplacer cette adresse par celle du serveur local de l'établissement.

## 1. Variables d'environnement

Configurer sur le serveur, sans les commiter dans Git :

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` : connexion PostgreSQL.
- `JWT_SECRET` : clé Base64 générée aléatoirement, représentant au moins 32 octets après décodage.
- `ASTRA_BOOTSTRAP_TOKEN` : secret temporaire pour l'initialisation du premier administrateur.

## 2. Initialiser le premier administrateur

L'endpoint n'est utilisable que si aucun compte n'existe. Il faut fournir le secret temporaire dans `X-Setup-Token`.

```http
POST /api/setup/first-admin
Content-Type: application/json
X-Setup-Token: <SECRET_TEMPORAIRE>
```

```json
{
  "username": "admin",
  "password": "<MOT_DE_PASSE_FORT_DE_12_CARACTERES_MINIMUM>",
  "firstName": "Administrateur",
  "lastName": "Astra-School",
  "email": "admin@exemple.ml",
  "phone": ""
}
```

Après la création, retirer `ASTRA_BOOTSTRAP_TOKEN` de l'environnement du serveur. L'endpoint refusera toute nouvelle initialisation même si le secret est conservé.

## 3. Se connecter

```http
POST /api/auth/login
Content-Type: application/json
```

```json
{
  "username": "admin",
  "password": "<MOT_DE_PASSE>"
}
```

La réponse fournit un jeton JWT. Le transmettre ensuite dans l'en-tête `Authorization: Bearer <accessToken>`.

## 4. Changer le mot de passe

Tout compte créé par un administrateur doit changer son mot de passe avant d'accéder aux autres routes.

```http
POST /api/auth/change-password
Authorization: Bearer <accessToken>
Content-Type: application/json
```

```json
{
  "currentPassword": "<MOT_DE_PASSE_TEMPORAIRE>",
  "newPassword": "<NOUVEAU_MOT_DE_PASSE_FORT>"
}
```

Après le changement, se reconnecter avec le nouveau mot de passe.

## 5. Routes d'administration

Toutes les routes ci-dessous exigent un JWT et la permission indiquée.

| Méthode | Route | Permission | Fonction |
|---|---|---|---|
| GET | `/api/admin/users` | `USER_READ` | Lister les utilisateurs |
| POST | `/api/admin/users` | `USER_CREATE` | Créer un utilisateur |
| PATCH | `/api/admin/users/{id}` | `USER_UPDATE` | Modifier le profil |
| POST | `/api/admin/users/{id}/disable` | `USER_DISABLE` | Désactiver |
| POST | `/api/admin/users/{id}/enable` | `USER_UPDATE` | Réactiver |
| PUT | `/api/admin/users/{id}/roles` | `ROLE_ASSIGN` | Remplacer les rôles |
| GET | `/api/admin/roles` | `USER_READ` | Lister les rôles |

La création d'un compte requiert `username`, `temporaryPassword`, `firstName`, `lastName` et une liste `roles`. Le mot de passe temporaire doit comporter au moins 12 caractères et au maximum 72 octets en UTF-8.

## 6. Rôles disponibles

Les rôles sont créés par migration : `ADMINISTRATEUR`, `PROMOTEUR`, `PROVISEUR`, `CENSEUR`, `SURVEILLANT_GENERAL`, `ECONOME`, `SECRETAIRE` et `ENSEIGNANT`.

Les permissions des rôles métier sont installées par les migrations V6 et suivantes. La matrice détaillée et les périmètres fonctionnels sont décrits dans `MATRICE-ROLES-PERMISSIONS.md`. Seul `ADMINISTRATEUR` reçoit automatiquement l'intégralité du catalogue ; le Proviseur dispose notamment de la lecture des comptes, de la gestion du calendrier scolaire et de la mise à jour du profil institutionnel.

## 7. Profil de l'établissement

Le profil unique de l'établissement est exposé par :

| Méthode | Route | Permission | Fonction |
|---|---|---|---|
| GET | `/api/establishment` | `ESTABLISHMENT_READ` | Lire l'identité institutionnelle |
| PUT | `/api/establishment` | `ESTABLISHMENT_UPDATE` | Enregistrer le profil |

Exemple de corps pour `PUT` :

```json
{
  "name": "Lycée privé Exemple",
  "slogan": "Devise de l'établissement",
  "logoPath": "/opt/astra-school/uploads/logo.png",
  "address": "Adresse de l'établissement",
  "phone": "+223 ...",
  "email": "contact@exemple.ml",
  "academyName": "Académie d'Enseignement ...",
  "capName": "CAP ...",
  "country": "Mali",
  "additionalInformation": {}
}
```

La table `establishment_profile` est singleton. La mise à jour est auditée. Le champ `logoPath` désigne un chemin local déjà présent sur le serveur ; le téléversement du logo depuis l'interface n'est pas encore disponible.

## 8. Règles de sécurité

- Un nom d'utilisateur est unique sans distinction de casse.
- Un utilisateur ne peut pas désactiver son propre compte.
- Le dernier administrateur actif ne peut pas être désactivé ni perdre son rôle.
- Les changements de compte, de rôles et de mot de passe sont journalisés.
- Les permissions sont relues en base à chaque requête authentifiée.


## 9. Protection contre les tentatives de connexion

Après un nombre configurable d'échecs de mot de passe, le compte est temporairement verrouillé. Les valeurs par défaut sont cinq échecs et quinze minutes de verrouillage.

Variables de configuration :
- `LOGIN_MAX_FAILED_ATTEMPTS` : seuil d'échecs (défaut : `5`).
- `LOGIN_LOCK_MINUTES` : durée du verrouillage en minutes (défaut : `15`).

Les tentatives ayant conduit à un verrouillage sont inscrites dans le journal d'audit. Une connexion réussie remet le compteur à zéro. Les comptes désactivés ou déjà verrouillés ne voient pas leur compteur prolongé par de nouvelles requêtes de connexion.


## 10. Garantie de conservation d'un administrateur actif

Les opérations de désactivation d'un compte administrateur et de retrait du rôle `ADMINISTRATEUR` sont sérialisées par verrouillage transactionnel de la ligne du rôle administrateur dans PostgreSQL. La vérification du dernier administrateur est répétée après acquisition du verrou. Cela évite que deux opérations concurrentes retirent simultanément les droits des deux derniers administrateurs.
