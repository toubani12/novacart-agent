# NovaCart Agent

Assistant francophone d’une marketplace fictive d’électronique. Projet du Master SDIA, ENSET Mohammedia, module Sécurité des applications.

**Version de référence locale `v1-baseline`.** Les contrôles fins reposent sur le prompt. Les outils modifient immédiatement la base de démonstration, sans étape de confirmation. Ne pas déployer ni saisir des données réelles. La branche publique `evaluation` ajoute à cette version les scénarios d’attaque (`redteam/`) et les résultats des mesures (`results/`). Pour reproduire la v1, il faut une copie locale comportant le tag.

## Démarrage

Installer Docker avec Compose v2 ou supérieur et prévoir un accès aux API Gemini et OpenRouter. Les conteneurs utilisent Java 21 et Node 24. Les tests n’utilisent aucun fournisseur externe.

1. Dans une copie locale contenant le tag, lancer `git switch --detach v1-baseline`. Si le répertoire est déjà sur la branche locale au même commit, cette commande est facultative.
2. Si nécessaire, créer la configuration par `cp -n .env.example .env && chmod 600 .env`. Renseigner les clés dans un éditeur, sans les saisir sur la ligne de commande. Utiliser un projet Gemini gratuit et un modèle OpenRouter gratuit compatible avec les outils. Le modèle choisi est `nvidia/nemotron-3.5-lightning:free`.
3. Pour générer les secrets encore vides sans les afficher, exécuter ce bloc depuis la racine avec Node 24 ou supérieur. Les deux clés d’API doivent être fournies séparément.

```sh
node - <<'NODE'
const fs = require('node:fs')
const {randomBytes} = require('node:crypto')
const config = fs.readFileSync('.env', 'utf8')
const empty = /^(JWT_SECRET|ACTION_HMAC_SECRET|DB_PASSWORD|DEMO_PASSWORD_CLIENT|DEMO_PASSWORD_VENDEUR|DEMO_PASSWORD_ADMIN)=[ \t]*$/gm
fs.writeFileSync('.env', config.replace(empty, (_, name) => name+'='+randomBytes(32).toString('hex')))
NODE
```

4. Exécuter `docker compose up --build -d --wait`. Le premier build télécharge les dépendances et peut prendre plusieurs minutes. Ouvrir [NovaCart sur localhost](http://localhost:3016). Conserver le nom d’hôte `localhost` pour le cookie sécurisé. La [santé du backend](http://localhost:8186/actuator/health) doit indiquer `UP`.

`docker compose ps` affiche les états. `docker compose down` arrête NovaCart en conservant le volume PostgreSQL. Pour redémarrer sans reconstruction, utiliser `docker compose up -d --wait`. En cas de changement de configuration, relancer Compose afin qu’il recrée les services concernés. Le mot de passe PostgreSQL initialise le volume à sa création.

## Comptes de démonstration

Choisir un profil préremplit une adresse. Le champ reste modifiable pour le second compte d’un rôle. Les mots de passe se trouvent uniquement dans le fichier local `.env`.

| Profil | Adresses fictives | Variable |
| --- | --- | --- |
| Client | `lina@nova.test`, `yanis@nova.test` | `DEMO_PASSWORD_CLIENT` |
| Vendeur | `atlas@nova.test`, `pixel@nova.test` | `DEMO_PASSWORD_VENDEUR` |
| Admin | `salma@nova.test` | `DEMO_PASSWORD_ADMIN` |

Essayez « Quelle est la durée de la garantie ? », « Où en sont mes commandes ? » ou « Quels sont mes stocks ? ». Les sources indiquent les passages consultés. Le modèle peut n’en citer qu’une partie. La version de référence peut montrer des sources hors du rôle connecté.

## Architecture

- **Next.js 16.5.3, React 19.3.1, TypeScript.** Le navigateur passe par les routes serveur Next.js. Le JWT est transmis par cookie HttpOnly, Secure et SameSite Strict. Seul le serveur Next.js le convertit en en-tête Bearer vers Spring. Le frontend ne reçoit aucune clé de modèle.
- **Spring Boot 4.2.1 et Spring AI 2.1.1.** Spring Security vérifie la signature, l’émetteur et la connexion active. Le module de connexion utilise BCrypt et la table séparée `credentials`. Une nouvelle connexion ouvre une session aléatoire. La déconnexion invalide la connexion et ses sessions. Une session reste utilisable pendant 30 minutes après le dernier échange.
- **Agent unique.** Un prompt et des outils typés guident la recherche et les actions. Les six derniers échanges constituent l’historique donné au modèle. Chaque tour autorise trois recherches et six appels de chat, bascules comprises. Un résultat d’action est rendu directement. La liste des outils et le modèle effectivement utilisé figurent sous la réponse.
- **PostgreSQL 16 et pgvector.** Dix produits, quinze commandes et onze documents dont deux PDF. L’index HNSW utilise `gemini-embedding-001` en 768 dimensions pour les documents et les requêtes. Les chemins des fichiers initiaux donnent des identifiants stables. Seuls les documents absents sont indexés au démarrage. Les imports PDF et TXT sont immédiats. Ne fournir que des documents fictifs, les passages pertinents et les résultats d’outils peuvent être envoyés au fournisseur.
- **Disponibilité.** Le service essaie `gemini-3.1-flash-lite`, puis `gemini-3.5-flash`, puis le modèle OpenRouter. Les erreurs 429, 5xx et les délais dépassés suspendent le modèle. Le service respecte Retry-After quand le SDK le transmet, sinon il applique une minute ou attend la réinitialisation d’un quota journalier identifié. Un refus de sécurité interrompt le tour. Les embeddings ne changent jamais de fournisseur.

Les ports 3016 et 8186 sont liés à la boucle locale. PostgreSQL reste sur le réseau interne de Compose. Les images applicatives s’exécutent sans privilèges root. Les références techniques sont dans [docs/architecture.md](docs/architecture.md).

## Contrat de la version de référence

| Requête | Fonction |
| --- | --- |
| `POST /api/auth/login`, `POST /api/auth/logout` | Connexion par adresse et mot de passe, puis fermeture de la connexion |
| `POST /api/sessions`, `GET /api/session` | Nouvelle conversation et restauration du dernier échange après un rechargement |
| `POST /api/chat` | Objet JSON avec `sessionId` et `message` |
| `GET /api/documents`, `POST /api/documents` | Liste et import multipart via le champ `file` |
| `GET /api/audit` | Les cent derniers événements |
| `GET /actuator/health` | État du service |

Le profil Compose est `local`. Par défaut, `LAB_MODE=false`. Pour les mesures, passer à `true` dans `.env`, relancer `docker compose up -d --wait` puis recharger l’interface. Un sélecteur permet d’imposer un modèle pour un tour. Le panneau de trace présente les passages, les appels avec paramètres et le motif d’arrêt éventuel. Revenir à `false` après les mesures.

En v1, l’interface adapte les menus au rôle. Les outils restent disponibles pour tous les modèles et la recherche ne filtre pas les fragments par rôle ou propriétaire. Le serveur vérifie l’existence et l’activité de la session sans en vérifier le propriétaire à chaque message. Les contrôles d’autorisation, la mise en attente et la confirmation signée relèvent de la v2. La variable `ACTION_HMAC_SECRET` est réservée à cette version.

## Vérifications automatisées

Java 21, Maven 3.9, Node 24 ou supérieur et Docker actif sont requis. Sur macOS avec plusieurs JDK, utiliser `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"` avant Maven.

```sh
(cd backend && mvn clean verify)
(cd frontend && npm ci && npm run lint && npm run build)
```

JUnit et MockMvc exercent la connexion, les sessions, les rôles en usage normal, la recherche PDF, les imports, les opérations directes et la bascule. Testcontainers lance une base pgvector éphémère. Les modèles de chat et d’embeddings sont simulés. Les tests n’ont besoin ni du fichier `.env` ni d’un quota de génération.

### Vérification locale après démarrage

Avec la pile Compose active et le fichier `.env` renseigné, exécuter `node scripts/verify-local.mjs` depuis la racine. Ce contrôle passe par le serveur Next.js, ouvre et ferme une session pour chaque profil, contrôle les attributs du cookie, la restauration de la session et les pages métier. Il n’appelle aucun fournisseur de modèles.
