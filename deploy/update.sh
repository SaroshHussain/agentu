#!/usr/bin/env bash
set -euo pipefail
umask 077

readonly project_dir=/mnt/data/code/java/agentu
readonly state_dir="$HOME/.local/state/agentu/deploy"
readonly remote=https://github.com/SaroshHussain/agentu.git
readonly live_image=agentu-backend:local
readonly public_host=agentu.mudasarmajeed5.tech
compose=(docker compose --project-directory "$project_dir" -f "$project_dir/compose.yaml")
if [[ -f "$project_dir/compose.override.yaml" ]]; then
  compose+=(-f "$project_dir/compose.override.yaml")
fi

mkdir -p "$state_dir"
exec 9>"$state_dir/lock"
flock -n 9 || exit 0

deployed=$(cat "$state_dir/deployed")
read -r revision ref < <(timeout 25s git ls-remote --exit-code "$remote" refs/heads/main)
[[ "$revision" =~ ^[0-9a-f]{40}$ && "$ref" == refs/heads/main ]]
if [[ "$revision" == "$deployed" ]]; then
  exit 0
fi

# Delay retries of the same revision while allowing a new push through promptly.
if [[ -f "$state_dir/attempted" && $(cat "$state_dir/attempted") == "$revision" ]] &&
   [[ $(find "$state_dir/attempted" -mmin -5 -print) ]]; then
  exit 0
fi
printf '%s\n' "$revision" > "$state_dir/attempted"

work=$(mktemp -d "$state_dir/build.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
git -C "$work" init --quiet
git -C "$work" fetch --quiet --depth=1 "$remote" "$revision"
git -C "$work" checkout --quiet --detach FETCH_HEAD
test "$(git -C "$work" rev-parse HEAD)" = "$revision"
for file in Dockerfile .dockerignore; do
  if [[ ! -f "$work/$file" ]]; then
    cp -- "$project_dir/$file" "$work/$file"
  fi
done

candidate="agentu-backend:$revision"
docker build --network host --label "org.opencontainers.image.revision=$revision" \
  --tag "$candidate" "$work"

# A completed build must not replace a newer main revision.
read -r latest _ < <(timeout 25s git ls-remote --exit-code "$remote" refs/heads/main)
if [[ "$latest" != "$revision" ]]; then
  printf 'Skipping superseded revision %s\n' "$revision"
  exit 0
fi

health() {
  local response
  response=$(curl -fsS --max-time 10 -w '\n%{http_code}' "$@" 2>/dev/null) || return 1
  [[ "$response" == $'{"status":"UP"}\n200' ]]
}

healthy() {
  for _ in {1..20}; do
    if health http://127.0.0.1:18080/api/health &&
       { health "https://$public_host/api/health" ||
         health --doh-url https://dns.google/dns-query --resolve dns.google:443:8.8.8.8 \
           "https://$public_host/api/health"; }; then
      return 0
    fi
    sleep 2
  done
  return 1
}

container=$("${compose[@]}" ps --all -q backend)
if [[ -n "$container" ]]; then
  previous=$(docker inspect --format '{{.Image}}' "$container")
else
  previous=$(docker image inspect --format '{{.Id}}' "$live_image")
fi
docker tag "$previous" agentu-backend:rollback
docker tag "$candidate" "$live_image"
if "${compose[@]}" up -d --no-build backend && healthy; then
  printf '%s\n' "$revision" > "$state_dir/deployed.next"
  mv -T -- "$state_dir/deployed.next" "$state_dir/deployed"
  printf 'Deployed %s and verified local and public health\n' "$revision"
else
  printf 'Deployment failed for %s. Restoring previous image.\n' "$revision" >&2
  docker tag agentu-backend:rollback "$live_image"
  "${compose[@]}" up -d --no-build backend
  healthy || printf 'Previous image did not pass health checks after rollback.\n' >&2
  exit 1
fi
