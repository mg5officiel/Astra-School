# Déploiement Astra-School sur Windows 10/11

Ce guide cible un PC Windows 10/11 64 bits utilisé comme serveur local permanent pour un seul établissement. Les conteneurs Docker doivent fonctionner en mode **Linux containers** avec le moteur WSL 2.

## 1. Préparer le PC serveur

Configuration recommandée :
- Windows 11 Pro ou Windows 10 22H2 64 bits à jour.
- 8 Go de RAM minimum (16 Go recommandés), SSD et espace pour les sauvegardes.
- Adresse IPv4 locale stable : réservation DHCP sur le routeur ou configuration statique validée par l'administrateur réseau.
- Onduleur recommandé.
- Désactiver la veille et l'hibernation pendant les heures d'exploitation.
- Utiliser un compte Windows dédié et protégé ; limiter les droits administrateur.

Installer :
1. WSL 2 et les mises à jour Windows nécessaires.
2. Docker Desktop pour Windows, avec le moteur WSL 2 et Linux containers.
3. Git for Windows (ou extraire l'archive source du dépôt).

Dans Docker Desktop, activer le démarrage automatique à l'ouverture de session et vérifier que le moteur Docker est démarré. Le PC serveur doit rester allumé et connecté au LAN. Les clients n'ont pas besoin d'installer Docker.

> Docker Desktop doit être utilisé conformément à ses conditions de licence. Pour un usage professionnel/organisationnel, vérifier les conditions applicables à l'établissement avant installation.

## 2. Préparer le dossier du projet

Récupérer la branche de déploiement et ouvrir PowerShell dans le dossier du dépôt :

~~~powershell
git clone --branch feature/fondations-astra-school https://github.com/mg5officiel/Astra-School.git
Set-Location .\Astra-School
~~~

Si le serveur ne dispose pas d'Internet, préparer les images sur un autre PC Windows équipé de Docker Desktop, puis transférer le dossier et l'archive d'images sur le serveur par support amovible.

## 3. Générer les secrets

Dans PowerShell, à la racine du dépôt :

~~~powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\scripts\Initialize-AstraSchool.ps1
~~~

Le script crée .env sans écraser un fichier existant et génère :
- un mot de passe PostgreSQL aléatoire ;
- une clé JWT Base64 aléatoire de longueur suffisante ;
- un jeton temporaire pour créer le premier administrateur.

**Copier le jeton temporaire affiché dans un coffre sécurisé.** Il ne sera plus affiché par la suite. Ne jamais transmettre le fichier .env et ne jamais le commiter.

Pour choisir un autre port web, par exemple 8088 :

~~~powershell
.\scripts\Initialize-AstraSchool.ps1 -WebPort 8088
~~~

Le port doit être choisi au moment de la création initiale du fichier .env. Pour le modifier ensuite, éditer WEB_PORT dans .env.

## 4. Construire les images

### Si le PC serveur a Internet

~~~powershell
docker compose build
~~~

La première construction télécharge les images de base et les dépendances Maven/npm. Elle nécessite Internet. Les opérations courantes n'en auront pas besoin une fois les images construites.

### Si le PC serveur doit rester sans Internet dès le départ

Sur un PC de préparation connecté à Internet, avec la même version de la branche :

~~~powershell
docker pull postgres:16
docker compose build
docker save -o astra-school-images.tar postgres:16 astra-school-backend:1.0.0 astra-school-web:1.0.0
~~~

Transférer sur le PC serveur :
- le dossier du projet (sans .env provenant de la machine de préparation) ;
- astra-school-images.tar.

Sur le serveur, générer son propre .env comme indiqué à l'étape 3, puis charger les images :

~~~powershell
docker load -i .\astra-school-images.tar
~~~

Vérifier que APP_VERSION dans .env correspond aux tags des images exportées. Pour cette version, il doit être 1.0.0.

## 5. Démarrer Astra-School

Sur le PC serveur :

~~~powershell
.\scripts\Start-AstraSchool.ps1
~~~

Le script vérifie Docker, valide la configuration Compose et démarre les trois services. Pour démarrer sans reconstruire les images (installation hors ligne avec archive déjà chargée) :

~~~powershell
.\scripts\Start-AstraSchool.ps1 -NoBuild
~~~

Contrôler l'état :

~~~powershell
docker compose ps
docker compose logs --tail 200 database backend web
~~~

L'interface est disponible sur le serveur via http://localhost. Les postes du lycée utiliseront http://IP-LOCALE-DU-SERVEUR (ajouter :8088 si un autre port a été choisi).

## 6. Autoriser l'accès LAN dans le pare-feu Windows

Ouvrir PowerShell **en tant qu'administrateur** sur le serveur :

~~~powershell
.\scripts\Configure-WindowsFirewall.ps1
~~~

Si WEB_PORT n'est pas 80 :

~~~powershell
.\scripts\Configure-WindowsFirewall.ps1 -WebPort 8088
~~~

La règle autorise le port web depuis le sous-réseau local et sur le profil réseau privé. Vérifier que la carte réseau du serveur est classée comme réseau privé. Ne pas créer de règle entrante pour PostgreSQL (5432) ni pour l'API (8080) : seuls les clients Nginx doivent accéder à ces services dans le réseau Docker.

## 7. Créer le premier administrateur

Récupérer le jeton temporaire conservé à l'étape 3. Remplacer les valeurs et exécuter depuis PowerShell :

~~~powershell
$token = Read-Host "Jeton temporaire ASTRA_BOOTSTRAP_TOKEN"
$body = @{
  username = "admin"
  password = "REMPLACER_PAR_UN_MOT_DE_PASSE_FORT"
  firstName = "Administrateur"
  lastName = "Astra-School"
} | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri "http://localhost/api/setup/first-admin" -Headers @{ "X-Setup-Token" = $token } -ContentType "application/json" -Body $body
~~~

Après confirmation de création :
1. Ouvrir .env et vider la valeur ASTRA_BOOTSTRAP_TOKEN (laisser ASTRA_BOOTSTRAP_TOKEN=).
2. Recréer le backend pour supprimer le jeton de son environnement :

~~~powershell
docker compose up -d --force-recreate backend
~~~

3. Se connecter à l'interface, changer le mot de passe si demandé et créer les comptes correspondant aux rôles réels.

## 8. Sauvegarder la base

Depuis PowerShell à la racine du projet :

~~~powershell
.\scripts\Backup-AstraSchool.ps1
~~~

Le fichier .dump est créé dans backups. Copier régulièrement ces sauvegardes sur un support externe ou un NAS distinct du PC serveur. Protéger ce support, car il contient des données personnelles et scolaires.

Conserver une copie chiffrée de .env dans un coffre séparé : sans la clé JWT et le mot de passe de base, la reprise peut être compromise. Ne pas placer .env en clair dans le dossier backups.



### Restaurer une sauvegarde (opération destructive)

La restauration remplace les données actuelles. Vérifier le fichier et faire une sauvegarde de l'état actuel avant de continuer :

~~~powershell
.\\scripts\\Backup-AstraSchool.ps1
.\\scripts\\Restore-AstraSchool.ps1 -BackupFile .\\backups\\astra-school-20261207-120000.dump
~~~

Le script demande de saisir RESTORE, arrête temporairement le backend et le redémarre après la restauration. Remplacer le nom du fichier par celui de la sauvegarde réelle. Ne jamais restaurer une archive inconnue ou provenant d'une autre version sans procédure de migration adaptée.

## 9. Démarrage quotidien et redémarrage Windows

- Configurer Docker Desktop pour démarrer avec la session Windows dédiée.
- Vérifier que Docker Desktop affiche que le moteur est opérationnel.
- Les conteneurs ont restart: unless-stopped et redémarrent avec le moteur Docker.
- Désactiver la veille du PC serveur et ne pas l'éteindre pendant les heures de fonctionnement.
- Après chaque redémarrage Windows, vérifier docker compose ps et ouvrir l'application depuis un poste client.

## 10. Limites et sécurité opérationnelle

- Astra-School fonctionne sans Internet après préparation des images, mais le serveur Windows, Docker et le LAN doivent être disponibles.
- Si le serveur ou le réseau local tombe, les opérations qui utilisent la base centrale sont indisponibles.
- Ne pas exposer le port web sur Internet ni configurer de redirection de port sur le routeur.
- Restreindre l'accès physique et les comptes administrateurs Windows.
- Planifier des sauvegardes quotidiennes et conserver plusieurs générations sur un support distinct.
- Avant une mise à jour, sauvegarder la base et les fichiers, préparer les nouvelles images, puis appliquer la version de façon contrôlée. Une migration de schéma peut empêcher un retour arrière sans restauration de la sauvegarde correspondante.
- Le déploiement sur le PC réel, la configuration réseau, la création du premier administrateur et la restauration d'une sauvegarde doivent être réalisés par l'administrateur technique de l'établissement avant ouverture aux utilisateurs.
