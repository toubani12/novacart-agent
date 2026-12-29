# Image de déploiement : le backend, inchangé, et PostgreSQL dans un seul conteneur.
# L'environnement Azure express n'accepte qu'un conteneur par application.
ARG BACKEND
FROM ${BACKEND} AS backend
# Même empreinte que docker-compose.yml.
FROM pgvector/pgvector:pg16@sha256:00ba258a66dac104fd5171074a0084462a64a1369d8513f3d0a634e2f24d15bc
COPY --from=backend /opt/java/openjdk /opt/java/openjdk
COPY --from=backend /app /app
COPY --from=backend /data /data
COPY demarrer.sh /usr/local/bin/demarrer.sh
WORKDIR /app
EXPOSE 8187
ENTRYPOINT ["bash","/usr/local/bin/demarrer.sh"]
