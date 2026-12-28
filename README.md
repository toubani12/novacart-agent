# NovaCart Agent

Assistant francophone pour une marketplace fictive d’électronique. Projet du Master SDIA, ENSET Mohammedia, module Sécurité des applications.

## Préparation

Copier `.env.example` vers `.env` si ce fichier n’existe pas encore. Renseigner les deux clés et générer un secret différent pour chaque champ restant, par exemple avec `openssl rand -hex 32`. Conserver `LAB_MODE=false`. Ne jamais publier ce fichier.

`docker compose up -d db` initialise PostgreSQL 16 avec pgvector dans un volume dédié, sans port publié sur l’hôte. `docker compose down` conserve le volume.

La branche publique contient la préparation. La première version expérimentale reste locale. Elle ne doit jamais être déployée.
