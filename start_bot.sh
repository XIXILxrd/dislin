#!/bin/sh
set +x
set -eu

usage() {
    printf 'Usage: sh %s [discord-token]\n' "$0"
    printf 'Without an argument, use TOKEN from the environment or enter the token at the prompt.\n'
    printf 'To use an existing Lavalink server, set SERVER_ADDRESS and SERVER_PASSWORD.\n'
    printf 'Optional: SERVER_PORT (default 2333) and DOCKER_NETWORK (for an existing server).\n'
}

case "${1:-}" in
    -h|--help) usage; exit 0 ;;
esac
if [ "$#" -gt 1 ] || { [ "$#" -eq 1 ] && [ -z "$1" ]; }; then
    usage >&2
    exit 2
fi
if ! command -v docker >/dev/null 2>&1; then
    printf 'Docker CLI was not found.\n' >&2
    exit 127
fi

project_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
image=dislin:local
lavalink_image=ghcr.io/lavalink-devs/lavalink:4.2.2
lavalink_config="$project_dir/lavalink/application.yml"
network_id=
lavalink_id=
bot_id=
input_mode=

restore_input() {
    if [ -n "$input_mode" ]; then
        stty "$input_mode" || :
        input_mode=
        printf '\n' >&2
    fi
}

cleanup() {
    restore_input
    if [ -n "$bot_id" ]; then
        docker stop --time 10 "$bot_id" >/dev/null 2>&1 || :
        docker rm --force "$bot_id" >/dev/null 2>&1 || :
    fi
    if [ -n "$lavalink_id" ]; then
        docker rm --force "$lavalink_id" >/dev/null 2>&1 || :
    fi
    if [ -n "$network_id" ]; then
        docker network rm "$network_id" >/dev/null 2>&1 || :
    fi
}

wait_for_lavalink() {
    attempts=0
    while [ "$attempts" -lt 60 ]; do
        if docker exec "$lavalink_id" bash -c 'exec 3<>/dev/tcp/127.0.0.1/"$SERVER_PORT"' >/dev/null 2>&1; then
            return 0
        fi
        if [ "$(docker inspect --format '{{.State.Running}}' "$lavalink_id")" != true ]; then
            break
        fi
        attempts=$((attempts + 1))
        sleep 2
    done
    printf 'Lavalink did not become ready.\n' >&2
    docker logs --tail 60 "$lavalink_id" >&2 || :
    return 1
}

trap cleanup 0
trap 'exit 130' INT
trap 'exit 143' TERM
trap 'exit 129' HUP

discord_token=${1:-${TOKEN:-}}
unset TOKEN
if [ -z "$discord_token" ]; then
    if [ -t 0 ]; then
        input_mode=$(stty -g)
        stty -echo
        printf 'Discord token: ' >&2
    fi
    IFS= read -r discord_token || :
    restore_input
    if [ -z "$discord_token" ]; then
        printf 'A Discord token is required.\n' >&2
        exit 2
    fi
fi

SERVER_PORT=${SERVER_PORT:-2333}
bot_network=${DOCKER_NETWORK:-}
if [ -n "${SERVER_ADDRESS:-}" ]; then
    : "${SERVER_PASSWORD:?Set SERVER_PASSWORD for the existing Lavalink server}"
elif [ ! -r "$lavalink_config" ]; then
    printf 'Lavalink config not found: %s\n' "$lavalink_config" >&2
    exit 1
fi

(
    unset SERVER_PASSWORD
    docker build --tag "$image" "$project_dir"
)

if [ -z "${SERVER_ADDRESS:-}" ]; then
    SERVER_PASSWORD=$(LC_ALL=C od -An -N32 -tx1 /dev/urandom | tr -d '[:space:]')
    if [ "${#SERVER_PASSWORD}" -ne 64 ]; then
        printf 'Could not generate the Lavalink password.\n' >&2
        exit 1
    fi
    network_id=$(docker network create "dislin-$$-$(date +%s)")
    bot_network=$network_id
    SERVER_ADDRESS=lavalink
    export SERVER_PASSWORD SERVER_PORT

    lavalink_id=$(docker run --detach --init --network "$network_id" --network-alias "$SERVER_ADDRESS" \
        --env SERVER_PASSWORD --env SERVER_PORT \
        --mount "type=bind,source=$lavalink_config,target=/opt/Lavalink/application.yml,readonly" \
        "$lavalink_image")
    printf 'Waiting for Lavalink…\n' >&2
    wait_for_lavalink
fi

TOKEN=$discord_token
unset discord_token
export TOKEN SERVER_ADDRESS SERVER_PORT SERVER_PASSWORD
set -- --init --env TOKEN --env SERVER_ADDRESS --env SERVER_PORT --env SERVER_PASSWORD
if [ -n "$bot_network" ]; then
    set -- "$@" --network "$bot_network"
fi

bot_id=$(docker create "$@" "$image")
unset TOKEN
# Keep the shell waiting so its signal traps can stop the containers.
docker start --attach "$bot_id" &
wait "$!"
