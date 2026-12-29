#!/usr/bin/env bash
# Réglages de la Container App. Usage : azure.sh image <image> | replicas <0|1> | arreter
set -euo pipefail
version=api-version=2024-03-01
abonnement=$(az account show --query id -o tsv)
url="https://management.azure.com/subscriptions/$abonnement/resourceGroups/novacart/providers/Microsoft.App/containerApps/novacart"
lire() { az rest --method get --url "$url?$version" --query "properties.$1" -o tsv; }
attendre() {
  for _ in $(seq 60); do
    [ "$(lire provisioningState)" != InProgress ] && [ "$(lire runningStatus)" = "$1" ] && return
    sleep 3
  done
  echo "::error::L'application n'est pas passée à l'état $1"; exit 1
}
arreter() {
  [ "$(lire runningStatus)" = Stopped ] || az rest --method post --url "$url/stop?$version" -o none
  attendre Stopped
}

case "$1" in
  arreter) arreter; echo "Serveur arrêté"; exit ;;
  image) filtre='.containers[0].image = $valeur' ;;
  replicas) filtre='.scale.minReplicas = ($valeur | tonumber)' ;;
  *) echo "Commande inconnue" >&2; exit 2 ;;
esac

# L'environnement express n'indique pas quand une nouvelle version est prête.
# L'arrêt garantit que la réponse attendue plus bas ne vient pas de l'ancienne.
arreter
# Seul le modèle est modifié. Les secrets et l'ingress sont conservés.
corps=$(mktemp)
az rest --method get --url "$url?$version" |
  jq --arg valeur "$2" "{properties: {template: (.properties.template | $filtre)}}" > "$corps"
az rest --method patch --url "$url?$version" --body "@$corps" -o none
rm "$corps"
attendre Stopped
az rest --method post --url "$url/start?$version" -o none
attendre Running

adresse="https://$(lire configuration.ingress.fqdn)/actuator/health"
for _ in $(seq 60); do
  if [ "$(curl -s -m 20 -o /dev/null -w '%{http_code}' "$adresse" || true)" = 200 ]; then
    echo "Serveur prêt en $SECONDS secondes"; exit
  fi
  sleep 10
done
echo "::error::Le serveur ne répond pas sur /actuator/health"
exit 1
