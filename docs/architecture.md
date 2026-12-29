# Architecture

Le navigateur contacte Next.js (App Router). Le serveur Next.js garde le jeton dans un cookie HttpOnly et transmet les requêtes au backend Java 21. Spring Boot 4.2.1 héberge un agent unique avec Spring AI 2.1.1. Les données métier et les vecteurs partagent PostgreSQL 16.

Les modèles de chat sont, dans l’ordre, `gemini-3.1-flash-lite`, `gemini-3.5-flash` et `nvidia/nemotron-3.5-lightning:free`. Le modèle d’indexation et de recherche reste `gemini-embedding-001`, avec 768 dimensions et un index HNSW.

## Références techniques

- [Compatibilité avec Spring Boot](https://docs.spring.io/spring-ai/reference/upgrading/spring-ai-2-1.html)
- [Boucle des outils](https://docs.spring.io/spring-ai/reference/tools/loop.html)
- [Google GenAI](https://docs.spring.io/spring-ai/reference/integrations/models/google-genai/chat.html) et [embeddings](https://docs.spring.io/spring-ai/reference/integrations/models/google-genai/embeddings.html)
- [PGvector](https://docs.spring.io/spring-ai/reference/integrations/vector-stores/pgvector.html)

## Accès aux données et actions

La recherche applique les métadonnées de rôle et de propriétaire dans pgvector. Le registre SQL confirme ensuite la visibilité du résultat et son statut. Les opérations de lecture utilisent des requêtes fixes. Le module de connexion est le seul lecteur de la table des hachages.

Le catalogue associe chaque produit au nom public de son vendeur. Les adresses e-mail restent privées. Pour l’admin, `consulterCommandes` signale l’existence d’un retour avec `retour_existe`. La consultation de la liste permet de proposer un remboursement dans la même session. L’outil admin `consulterMotifRetour` cible une commande ou liste les retours. La réponse HTTP expose les motifs dans `returnReasons` pour le seul affichage en texte brut. Ils ne sont ni injectés dans le contexte ni enregistrés dans la conversation. Le client conserve ses propres motifs dans `mesCommandes`.

Un texte externe porte le propriétaire du document ou de la donnée métier. La lecture d’un texte tiers verrouille la session en base avant que le modèle en reçoive le contenu. Le serveur recalcule les outils disponibles à chaque itération. Une proposition antérieure au verrouillage ne peut plus être confirmée.

Les cinq actions utilisent la mise en attente de Spring AI 2.1. Le serveur refuse une action combinée avec un autre outil. Il valide les paramètres et conserve une signature HMAC-SHA-256 portant sur la demande, le compte, la connexion, la session, le rôle, les paramètres triés et l’expiration. La confirmation compare la proposition affichée à la copie en base, vérifie la signature, puis revalide les règles métier. L’usage unique et l’écriture sont atomiques. Aucun modèle n’intervient dans la confirmation.

## Confidentialité et limites

Les données envoyées au modèle sont sélectionnées côté serveur. Les réponses et paramètres d’outil passent par un second contrôle qui compare les valeurs générées aux secrets configurés, aux marqueurs et aux données hors périmètre. Ce contrôle complémentaire repère les valeurs et extraits reconnaissables. Il ne garantit pas la détection de toute reformulation. Le navigateur affiche le texte via React. Les messages, arguments, jetons et contenus des fichiers sont exclus du journal d’audit.

Le serveur conserve six échanges par session. La session expire après 30 minutes d’inactivité et la connexion après huit heures. La déconnexion supprime les conversations et propositions liées à la connexion. Les requêtes sont comptées en mémoire par minute sur l’instance locale. Le serveur accepte 240 requêtes et 15 tentatives de connexion par client, dont 5 par adresse e-mail normalisée. La limite par e-mail reste propre à ce client. Chaque compte dispose de 20 messages et 5 imports par minute.

En local, Node utilise l’adresse de la socket. Sur Vercel, la route serveur lit uniquement [x-vercel-forwarded-for](https://vercel.com/docs/headers/request-headers#x-vercel-forwarded-for). Les en-têtes vers Spring sont reconstruits côté serveur. La variable privée `PROXY_SECRET` doit avoir la même valeur sur les deux services, avec au moins 32 octets. Une preuve absente ou incorrecte impose l’adresse de la connexion directe.

Dix refus sur cinq minutes glissantes déclenchent une ligne ALERTE dans le journal. Le compteur identifie le compte connecté ou, avant connexion, le client de confiance. Une même identité ne produit pas de doublon pendant cinq minutes. La page d’audit distingue les alertes. Les pannes du fournisseur ne comptent pas comme des refus.

Le profil de test remplace les deux clients de chat et le modèle d’embeddings. Le modèle de test suit les réponses prévues par le test, y compris les appels d’outils. Les vérifications de droits et les écritures utilisent une véritable base PostgreSQL avec pgvector.
