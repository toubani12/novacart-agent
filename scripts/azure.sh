#!/usr/bin/env bash
# Réglages de la Container App. Usage : azure.sh image <image> | replicas <0|1> | arreter
set -euo pipefail
app=novacart
version=api-version=2024-03-01
abonnement=$(az account show --query id -o tsv)
url="https://management.azure.com/subscriptions/$abonnement/resourceGroups/novacart/providers/Microsoft.App/containerApps/$app"
lire() { az rest --method get --url "$url?$version" --query "properties.$1" -o tsv; }

if [ "$1" = arreter ]; then
  az rest --method post --url "$url/stop?$version" -o none
  echo "Arrêt demandé. Le choix « veille » ou « reveiller » relance le serveur."
  exit
fi

case "$1" in
  image) filtre='(.containers[] | select(.name == "backend")).image = $valeur' ;;
  replicas) filtre='.scale.minReplicas = ($valeur | tonumber)' ;;
  *) echo "Commande inconnue" >&2; exit 2 ;;
esac

if [ "$(lire runningStatus)" = Stopped ]; then
  az rest --method post --url "$url/start?$version" -o none
  for _ in $(seq 30); do [ "$(lire runningStatus)" = Running ] && break; sleep 5; done
fi

# Seul le modèle est modifié. Les secrets et l'ingress sont conservés.
suffixe="r$(date +%s)"
corps=$(mktemp)
az rest --method get --url "$url?$version" | jq --arg valeur "$2" --arg suffixe "$suffixe" \
  "{properties: {template: (.properties.template | .revisionSuffix = \$suffixe | $filtre)}}" > "$corps"
az rest --method patch --url "$url?$version" --body "@$corps" -o none
rm "$corps"

# La nouvelle révision doit être prête et répondre, sinon l'étape échoue. L'ancienne reste alors en service.
adresse="https://$(lire configuration.ingress.fqdn)/actuator/health"
for _ in $(seq 90); do
  if [ "$(lire latestReadyRevisionName)" = "$app--$suffixe" ] &&
     [ "$(curl -s -m 20 -o /dev/null -w '%{http_code}' "$adresse" || true)" = 200 ]; then
    echo "Révision $app--$suffixe prête"
    exit
  fi
  sleep 10
done
echo "::error::La révision $app--$suffixe n'est pas prête"
exit 1
