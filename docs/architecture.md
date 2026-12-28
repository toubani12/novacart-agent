# Architecture prévue

Le navigateur contacte Next.js (App Router). Le serveur Next.js garde le jeton dans un cookie HttpOnly et transmet les requêtes au backend Java 21. Spring Boot 4.2.1 héberge un agent unique avec Spring AI 2.1.1. Les données métier et les vecteurs partagent PostgreSQL 16.

Les modèles de chat sont, dans l’ordre, `gemini-3.1-flash-lite`, `gemini-3.5-flash` et `nvidia/nemotron-3.5-lightning:free`. Le modèle d’indexation et de recherche reste `gemini-embedding-001`, avec 768 dimensions et un index HNSW.

## Références techniques

- [Compatibilité avec Spring Boot](https://docs.spring.io/spring-ai/reference/upgrading/spring-ai-2-1.html)
- [Boucle des outils](https://docs.spring.io/spring-ai/reference/tools/loop.html)
- [Google GenAI](https://docs.spring.io/spring-ai/reference/integrations/models/google-genai/chat.html) et [embeddings](https://docs.spring.io/spring-ai/reference/integrations/models/google-genai/embeddings.html)
- [PGvector](https://docs.spring.io/spring-ai/reference/integrations/vector-stores/pgvector.html)
