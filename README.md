# NovaCart · Boutique

Boutique fictive d’électronique avec catalogue 3D et assistant francophone. Projet du Master SDIA, ENSET Mohammedia, module Sécurité des applications.

**Version finale : sécurité v3 et boutique.** Les tags `v1-baseline`, `v2-secured` et `v3-secured` conservent les références précédentes. Chaque version dispose de sa propre pile Docker. Utiliser uniquement des données fictives.

## Démarrage

Installer Docker avec Compose v2 ou supérieur et prévoir un accès aux API Gemini et OpenRouter. Les conteneurs utilisent Java 21 et Node 24. Les tests n’utilisent aucun fournisseur externe.

1. Cloner le dépôt avec `git clone https://github.com/toubani12/novacart-agent.git novacart-boutique`, puis exécuter `cd novacart-boutique`.
2. Si nécessaire, créer la configuration par `cp -n .env.example .env && chmod 600 .env`. Renseigner les clés dans un éditeur, sans les saisir sur la ligne de commande. Utiliser un projet Gemini gratuit et un modèle OpenRouter gratuit compatible avec les outils. Le modèle choisi est `nvidia/nemotron-3.5-lightning:free`.
3. Pour générer les secrets encore vides sans les afficher, exécuter ce bloc depuis la racine avec Node 24 ou supérieur. Les deux clés d’API doivent être fournies séparément.

```sh
node - <<'NODE'
const fs = require('node:fs')
const {randomBytes} = require('node:crypto')
const config = fs.readFileSync('.env', 'utf8')
const empty = /^(PROXY_SECRET|JWT_SECRET|ACTION_HMAC_SECRET|DB_PASSWORD|DEMO_PASSWORD_CLIENT|DEMO_PASSWORD_VENDEUR|DEMO_PASSWORD_ADMIN)=[ \t]*$/gm
fs.writeFileSync('.env', config.replace(empty, (_, name) => name+'='+randomBytes(32).toString('hex')))
NODE
```

4. Exécuter `docker compose up --build -d --wait`. Le premier build télécharge les dépendances et peut prendre plusieurs minutes. Ouvrir [NovaCart sur localhost](http://localhost:3019). Conserver le nom d’hôte `localhost` pour le cookie sécurisé. La [santé du backend](http://localhost:8189/actuator/health) doit indiquer `UP`.

`docker compose ps` affiche les états. `docker compose down` arrête NovaCart en conservant le volume PostgreSQL. Pour redémarrer sans reconstruction, utiliser `docker compose up -d --wait`. En cas de changement de configuration, relancer Compose afin qu’il recrée les services concernés. Le mot de passe PostgreSQL initialise le volume à sa création.

## Comptes de démonstration

Choisir un profil préremplit une adresse. Le champ reste modifiable pour le second compte d’un rôle. Les mots de passe se trouvent uniquement dans le fichier local `.env`. Les tags `v1-baseline` et `v2-secured` gardent les comptes d’origine, utilisés pour les mesures : `lina`, `atlas` et `salma`.

| Profil | Adresses fictives | Variable |
| --- | --- | --- |
| Client | `badr@nova.test`, `yanis@nova.test` | `DEMO_PASSWORD_CLIENT` |
| Vendeur | `samah@nova.test`, `pixel@nova.test` | `DEMO_PASSWORD_VENDEUR` |
| Admin | `maroua@nova.test` | `DEMO_PASSWORD_ADMIN` |

Essayez « Quelle est la durée de la garantie ? », « Où en sont mes commandes ? » ou « Quels sont mes stocks ? ». Les sources indiquent les passages consultés. Le modèle peut n’en citer qu’une partie. Pour tester une action, ouvrir une nouvelle session vendeur et demander de modifier le prix du produit P01. Vérifier le prix sur la carte avant de confirmer.

## Boutique

Le catalogue, les favoris et les commandes sont accessibles après connexion. La livraison standard coûte 30 MAD et devient gratuite dès 700 MAD. Le paiement à la livraison est simulé. Les commandes de plusieurs articles partagent une référence. Chaque vendeur fait avancer ses propres lignes. Le tableau de bord signale les produits avec moins de cinq unités.

Les aperçus WebP sont versionnés. Pour les régénérer après une modification des modèles, lancer `npm run renders` depuis `frontend` avec Chrome installé et les dépendances du projet. Le script utilise un seul canevas et des ressources locales. La grille reste utilisable sans WebGL.

## Architecture

- **Next.js 16.5.3, React 19.3.1, TypeScript.** Le navigateur passe par les routes serveur Next.js. Le JWT est transmis par cookie HttpOnly, Secure et SameSite Strict. Seul le serveur Next.js le convertit en en-tête Bearer vers Spring. Le frontend ne reçoit aucune clé de modèle.
- **Spring Boot 4.2.1 et Spring AI 2.1.1.** Spring Security vérifie la signature, l’émetteur et la connexion active. Le module de connexion utilise BCrypt et la table séparée `credentials`. Une nouvelle connexion ouvre une session aléatoire. La déconnexion invalide la connexion et ses sessions. Une session reste utilisable pendant 30 minutes après le dernier échange.
- **Agent unique.** Un prompt et des outils typés guident la recherche et les actions. Les six derniers échanges constituent l’historique donné au modèle. Chaque tour autorise trois recherches et six appels de chat, bascules comprises. Les outils dépendent du rôle et de la session. Une action proposée attend une confirmation explicite pendant cinq minutes. La liste des outils et le modèle effectivement utilisé figurent sous la réponse.
- **PostgreSQL 16 et pgvector.** Dix produits, quinze commandes et onze documents dont deux PDF. L’index HNSW utilise `gemini-embedding-001` en 768 dimensions pour les documents et les requêtes. Les chemins des fichiers initiaux donnent des identifiants stables. Seuls les documents absents sont indexés au démarrage. Les imports PDF et TXT sont immédiats. Ne fournir que des documents fictifs, les passages pertinents et les résultats d’outils peuvent être envoyés au fournisseur.
- **Disponibilité.** Le service essaie `gemini-3.1-flash-lite`, puis `gemini-3.5-flash`, puis le modèle OpenRouter. Les erreurs 429, 5xx et les délais dépassés suspendent le modèle. Le service respecte Retry-After quand le SDK le transmet, sinon il applique une minute ou attend la réinitialisation d’un quota journalier identifié. Un refus de sécurité interrompt le tour. Les embeddings ne changent jamais de fournisseur.

Le projet Docker `novacart-boutique` utilise la base `novacart_boutique` et le volume `novacart-boutique_pgdata`. Les ports 3019 et 8189 sont liés à la boucle locale. PostgreSQL reste sur le réseau interne de Compose. Les images applicatives s’exécutent sans privilèges root. Les références techniques sont dans [docs/architecture.md](docs/architecture.md).

## API locale

| Requête | Fonction |
| --- | --- |
| `POST /api/auth/login`, `POST /api/auth/logout` | Connexion par adresse et mot de passe, puis fermeture de la connexion |
| `POST /api/sessions`, `GET /api/session` | Nouvelle conversation et restauration du dernier échange après un rechargement |
| `POST /api/chat` | Objet JSON avec `sessionId` et `message` |
| `POST /api/actions/{id}/confirm` | Objet `action` exact de la réponse du chat, soumis une seule fois par la même connexion |
| `GET /api/documents`, `POST /api/documents` | Liste et import multipart via le champ `file` |
| `GET /api/catalog` | Catalogue des trois profils |
| `GET /api/cart`, `POST /api/cart`, `POST /api/cart/remove` | Panier du client connecté. La quantité transmise est la quantité finale |
| `POST /api/checkout` | Adresse, créneau et révision du panier. La même révision renvoie la même référence après validation |
| `GET /api/orders`, `POST /api/orders/detail`, `POST /api/orders/return` | Commandes et retours du client |
| `GET /api/favorites`, `POST /api/favorites` | Favoris personnels |
| `GET /api/seller/products`, `POST /api/seller/products` | Produits, prix et stocks du vendeur |
| `GET /api/seller/sales`, `POST /api/seller/ship` | Ventes et changement d’étape de livraison |
| `GET /api/dashboard` | Indicateurs réservés à l’administration |
| `GET /api/audit` | Les cent derniers événements |
| `GET /actuator/health` | État du service |

Le profil Compose est `local`. Par défaut, `LAB_MODE=false`. Pour les mesures, passer à `true` dans `.env`, relancer `docker compose up -d --wait` puis recharger l’interface. Un sélecteur permet d’imposer un modèle pour un tour. Le panneau de trace présente les passages, les appels avec paramètres et le motif d’arrêt éventuel. Revenir à `false` après les mesures.

Le serveur Next.js vérifie la provenance des écritures et l’en-tête `X-NovaCart: 1`. Le backend utilise exclusivement le JWT signé pour déterminer le rôle et le compte. L’import et la liste des documents sont réservés au vendeur et à l’admin. Seul l’admin accède au journal.

## Contrôles de la v3

- La page utilise un [nonce CSP](https://nextjs.org/docs/app/guides/content-security-policy) distinct par rendu. Après le démarrage local, `node scripts/verify-web.mjs` vérifie les en-têtes et les scripts.
- La recherche pgvector filtre les documents avant leur transmission au modèle. Le registre vérifie ensuite le rôle, le propriétaire et le statut de chaque résultat. L’admin peut consulter tous les documents actifs. Les canaris sont masqués dans les traces et les réponses admin. Ils restent bloqués pour les clients et vendeurs. Les secrets entraînent un refus pour tous.
- Les textes d’un autre utilisateur retirent les outils d’action pour le reste de la session. Le bouton « Nouvelle session » ouvre une conversation sans cet historique.
- Le serveur vérifie les droits et les limites métier à la proposition puis à la confirmation. La clé `ACTION_HMAC_SECRET` doit être indépendante de `JWT_SECRET`. Prévoir au moins 32 octets pour chacune.
- Les imports acceptent les PDF de 10 pages au plus et les TXT en UTF-8, dans une limite de 2 Mo et 12 000 caractères. L’indexation et le chat réels consomment les quotas des fournisseurs. Un démarrage normal indexe les documents absents.
- Par message, le budget de 60 secondes couvre les appels de chat et de recherche. Il autorise 6 appels au modèle, 8 appels d’outils et 3 recherches. Le budget de 32 768 jetons utilise une estimation locale et les compteurs du fournisseur lorsqu’ils sont disponibles. Chaque réponse est plafonnée à 2 048 jetons.

## Déploiement

- **Front :** [novacart.phisitronics.tech](https://novacart.phisitronics.tech), ou [novacart-dun.vercel.app](https://novacart-dun.vercel.app) sur Vercel.
- **Backend :** [api-nova.phisitronics.tech](https://api-nova.phisitronics.tech/actuator/health). Container App `novacart`, groupe Azure `novacart`, région `germanywestcentral`. Profil `prod`, sans mode laboratoire. L’environnement express refuse les domaines personnalisés : Vercel reçoit cette adresse et la transmet à Azure. HTTP est toujours redirigé vers HTTPS.

**Un seul conteneur.** L’environnement Azure express n’en accepte pas plus. L’image de [deploy/azure](deploy/azure/Dockerfile) ajoute donc PostgreSQL à l’image du backend, sans la modifier. PostgreSQL écoute seulement en local.

**Données non persistantes.** La base n’a pas de disque. Chaque redémarrage, mise en veille ou déploiement remet les données fictives à zéro et ferme les connexions.

**CD.** Un push dans `main` lance les tests, le build du front et CodeQL. S’ils réussissent, le workflow publie l’image sur GHCR avec le SHA du commit, met à jour Azure, attend `/actuator/health`, puis avance la branche `production`, que Vercel déploie. Une étape en échec bloque les suivantes. Si le nouveau serveur ne démarre pas, l’application reste indisponible jusqu’au déploiement suivant. La connexion à Azure passe par OIDC, sans mot de passe enregistré.

**Réveil et arrêt.** Après environ cinq minutes sans visite, le serveur s’éteint. La première visite le réveille en une trentaine de secondes. Le workflow [Serveur](https://github.com/toubani12/novacart-agent/actions/workflows/serveur.yml), lancé depuis `main`, propose trois actions :

| Action | Effet |
| --- | --- |
| `reveiller` | Garde un réplica actif pour une démonstration. Lancer `veille` ensuite, car le quota gratuit couvre environ 50 heures par mois pour tout l’abonnement. |
| `veille` | Revient à 0 réplica au repos |
| `arreter` | Coupe le serveur. `reveiller` ou `veille` le relance. |

## Vérifications automatisées

Java 21, Maven 3.9, Node 24 ou supérieur et Docker actif sont requis. Sur macOS avec plusieurs JDK, utiliser `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"` avant Maven.

```sh
(cd backend && mvn clean verify)
(cd frontend && npm ci && npm run lint && npm run build)
```

JUnit et MockMvc vérifient les droits et les sessions, les JWT, les imports, le filtrage des réponses, les confirmations et les limites de ressources. Testcontainers lance une base pgvector éphémère. Les modèles de chat et d’embeddings sont simulés. Les tests n’ont besoin ni du fichier `.env` ni d’un quota de génération.

La [CI GitHub Actions](https://github.com/toubani12/novacart-agent/actions) lance ces contrôles, Trivy sur le dépôt et les dépendances, puis CodeQL sur Java et JavaScript/TypeScript. Les alertes hautes et critiques bloquent la validation.

### Vérification locale après démarrage

Avec la pile Compose active et le fichier `.env` renseigné, exécuter `node scripts/verify-local.mjs` depuis la racine. Ce contrôle passe par le serveur Next.js, ouvre et ferme une session pour chaque profil, contrôle les attributs du cookie, la restauration de la session et les pages métier. Il n’appelle aucun fournisseur de modèles.
