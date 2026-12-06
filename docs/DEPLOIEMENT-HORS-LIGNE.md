# Déploiement local hors ligne — Astra-School

Ce guide prépare un serveur central pour un seul établissement. Les postes du lycée accèdent à Astra-School avec un navigateur sur le réseau local. Internet n'est pas requis après le chargement des images Docker. Le serveur et le LAN doivent rester disponibles pour toute opération sur la base centrale.

## 1. Prérequis du serveur

- Ordinateur serveur dédié, de préférence avec onduleur et stockage SSD.
- Linux 64 bits recommandé.
- Docker Engine et le plugin Docker Compose installés.
- Adresse IP locale stable (réservation DHCP ou IP statique).
- Pare-feu : autoriser le port web choisi (80 par défaut) depuis le réseau scolaire ; ne pas exposer PostgreSQL au LAN.
- Espace disque adapté aux données, sauvegardes et journaux.

## 2. Préparer les secrets

Copier le fichier d'exemple puis remplacer toutes les valeurs :

```bash
cp .env.example .env
```

Générer des secrets sur le serveur :

```bash
openssl rand -base64 48
openssl rand -hex 32
```

- Placer le premier résultat dans `JWT_SECRET`.
- Placer le second dans `ASTRA_BOOTSTRAP_TOKEN` pour la première installation.
- Définir un mot de passe PostgreSQL long et unique dans `POSTGRES_PASSWORD`.
- Régler `WEB_PORT` si le port 80 est déjà utilisé.
- Ne jamais transmettre le fichier `.env`, ni le commiter.

## 3. Préparer les images pour un serveur sans Internet

Sur une machine de préparation disposant temporairement d'Internet et de Docker, dans le dépôt :

```bash
docker pull postgres:16
docker compose build
docker save postgres:16 astra-school-backend:1.0.0 astra-school-web:1.0.0 -o astra-school-images.tar
```

Transférer vers le serveur hors ligne :
- le dépôt (fichiers Compose, `.env.example`, configuration Nginx et Dockerfiles) ;
- l'archive `astra-school-images.tar` ;
- le fichier `.env` créé directement sur le serveur (ne pas le copier depuis un poste non sécurisé).

Charger les images sur le serveur :

```bash
docker load -i astra-school-images.tar
```

Vérifier que `APP_VERSION=1.0.0` correspond aux tags exportés dans `.env`.

## 4. Démarrer les services

Depuis le dossier du dépôt :

```bash
docker compose config
docker compose up -d
docker compose ps
```

Les services :
- `database` : PostgreSQL 16, volume persistant ; le port 5432 est publié uniquement sur l'interface loopback du serveur.
- `backend` : API Spring Boot ; Flyway applique les migrations au démarrage.
- `web` : interface React servie par Nginx ; Nginx transmet les requêtes `/api` à l'API.

Consulter les journaux en cas de problème :

```bash
docker compose logs --tail=200 database backend web
```

Depuis un poste du lycée, ouvrir `http://ADRESSE-IP-DU-SERVEUR` (ou le port défini dans `WEB_PORT`).

## 5. Créer le premier administrateur

Le premier compte se crée une seule fois. Pendant que `ASTRA_BOOTSTRAP_TOKEN` est encore présent :

```bash
curl -X POST "http://127.0.0.1/api/setup/first-admin" \
  -H "Content-Type: application/json" \
  -H "X-Setup-Token: VALEUR_AST​RA_BOOTSTRAP_TOKEN" \
  -d '{
    "username": "admin",
    "password": "REMPLACER_PAR_UN_MOT_DE_PASSE_FORT",
    "firstName": "Administrateur",
    "lastName": "Astra-School"
  }'
```

Remplacer les valeurs d'exemple. Le mot de passe initial doit respecter les exigences de l'API. Après confirmation de la création :

1. Supprimer `ASTRA_BOOTSTRAP_TOKEN` du fichier `.env`.
2. Recréer uniquement le backend pour retirer le secret de son environnement :

```bash
docker compose up -d --force-recreate backend
```

3. Se connecter depuis l'interface et vérifier le fonctionnement du changement de mot de passe.

## 6. Sauvegardes

Préparer un support distinct du disque principal. Exemple de sauvegarde PostgreSQL :

```bash
mkdir -p backups
docker compose exec -T database sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "backups/astra-school-$(date +%F-%H%M).dump"
```

Sauvegarder également le volume des fichiers lorsque le téléversement de fichiers sera activé et conserver une copie de `.env` dans un coffre sécurisé distinct. Ne pas déposer les secrets dans le dossier partagé des sauvegardes.

Restauration PostgreSQL (opération réservée à l'administrateur technique) :

```bash
docker compose stop backend
docker compose exec -T database sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner' < backups/SAUVEGARDE.dump
docker compose start backend
```

Effectuer périodiquement un exercice de restauration sur une base de test. Une sauvegarde non restaurée au moins une fois n'est pas considérée comme vérifiée.

## 7. Mise à jour et retour arrière

Avant chaque mise à jour :
1. Sauvegarder la base et les fichiers.
2. Préparer les nouvelles images avec un nouveau `APP_VERSION` (par exemple `1.1.0`) sur la machine de préparation.
3. Transférer et charger les images.
4. Modifier `APP_VERSION` dans `.env`, puis exécuter `docker compose up -d`.

Conserver les images de la version précédente. En cas de problème applicatif, remettre l'ancien `APP_VERSION` et redémarrer les services. Une migration de base peut rendre un retour arrière applicatif incompatible : restaurer aussi la sauvegarde correspondante si la nouvelle version a modifié le schéma ou les données.

## 8. Vérifications après installation

- Le site s'ouvre depuis deux postes clients du LAN.
- La connexion administrateur fonctionne et impose le changement du mot de passe temporaire.
- Le profil de l'établissement peut être enregistré par le Proviseur.
- Une année scolaire planifiée peut être créée puis ouverte.
- Les migrations sont appliquées et les journaux ne signalent aucune erreur.
- Les services redémarrent après un redémarrage du serveur.
- Les postes clients n'ont pas besoin d'Internet pour accéder à l'application.
- Le port PostgreSQL n'est pas accessible depuis le LAN.
- Une sauvegarde puis une restauration de test ont été effectuées.

## Limites et précautions

- Le mode hors ligne signifie sans Internet, pas sans serveur : si le serveur central ou le LAN tombe, les opérations nécessitant PostgreSQL sont indisponibles.
- Le projet ne fournit pas de réplication multi-serveurs ni de saisie différée hors connexion.
- Le chemin du logo est configurable dans le profil, mais son téléversement depuis l'interface n'est pas encore implémenté.
- Le module de documents scolaires imprimables est différé.
- Ce guide décrit le packaging Docker ; il reste à réaliser un test d'installation physique sur le matériel réel de l'établissement avant la mise en production.
