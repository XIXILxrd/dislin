#!/bin/sh
set +x
set -eu

usage() {
    printf 'Usage: sh %s [discord-token]\n' "$0"
    printf 'Without an argument, use TOKEN from the environment or enter the token at the prompt.\n'
    printf 'After a successful build, replaces the previous bot and locally managed Lavalink containers.\n'
    printf 'To use an existing Lavalink server, set SERVER_ADDRESS and SERVER_PASSWORD.\n'
    printf 'Optional: SERVER_PORT (default 2333) and DOCKER_NETWORK (for an existing server).\n'
    printf 'For local Lavalink, YOUTUBE_OAUTH_REFRESH_TOKEN enables YouTube OAuth.\n'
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
network_name=dislin-network
lavalink_name=dislin-lavalink
bot_name=dislin-bot
network_created=false
lavalink_created=false
bot_created=false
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
    if [ "$bot_created" = true ]; then
        docker stop --time 10 "$bot_name" >/dev/null 2>&1 || :
        docker rm --force "$bot_name" >/dev/null 2>&1 || :
    fi
    if [ "$lavalink_created" = true ]; then
        docker rm --force "$lavalink_name" >/dev/null 2>&1 || :
    fi
    if [ "$network_created" = true ]; then
        docker network rm "$network_name" >/dev/null 2>&1 || :
    fi
}

remove_previous_container() {
    if running=$(docker container inspect --format '{{.State.Running}}' "$1" 2>/dev/null); then
        printf 'Replacing container: %s\n' "$1" >&2
        if [ "$running" = true ]; then
            docker stop --time 10 "$1" >/dev/null
        fi
        docker rm "$1" >/dev/null
    fi
}

wait_for_lavalink() {
    attempts=0
    while [ "$attempts" -lt 60 ]; do
        if docker exec "$lavalink_name" bash -c 'exec 3<>/dev/tcp/127.0.0.1/"$SERVER_PORT"' >/dev/null 2>&1; then
            return 0
        fi
        if [ "$(docker container inspect --format '{{.State.Running}}' "$lavalink_name")" != true ]; then
            break
        fi
        attempts=$((attempts + 1))
        sleep 2
    done
    printf 'Lavalink did not become ready.\n' >&2
    docker logs --tail 60 "$lavalink_name" >&2 || :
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
else
    SERVER_PASSWORD=$(LC_ALL=C od -An -N32 -tx1 /dev/urandom | tr -d '[:space:]')
    if [ "${#SERVER_PASSWORD}" -ne 64 ]; then
        printf 'Could not generate the Lavalink password.\n' >&2
        exit 1
    fi
fi

(
    unset SERVER_PASSWORD YOUTUBE_OAUTH_REFRESH_TOKEN PLUGINS_YOUTUBE_OAUTH_REFRESHTOKEN
    docker build --tag "$image" "$project_dir"
)

remove_previous_container "$bot_name"

if [ -z "${SERVER_ADDRESS:-}" ]; then
    remove_previous_container "$lavalink_name"
    if ! docker network inspect "$network_name" >/dev/null 2>&1; then
        docker network create "$network_name" >/dev/null
        network_created=true
    fi
    bot_network=$network_name
    SERVER_ADDRESS=lavalink
    export SERVER_PASSWORD SERVER_PORT

    set -- --env SERVER_PASSWORD --env SERVER_PORT
    if [ -n "${YOUTUBE_OAUTH_REFRESH_TOKEN:-}" ]; then
        PLUGINS_YOUTUBE_OAUTH_REFRESHTOKEN=$YOUTUBE_OAUTH_REFRESH_TOKEN
        export PLUGINS_YOUTUBE_OAUTH_REFRESHTOKEN
        set -- "$@" --env PLUGINS_YOUTUBE_OAUTH_ENABLED=true \
            --env PLUGINS_YOUTUBE_OAUTH_REFRESHTOKEN --env PLUGINS_YOUTUBE_OAUTH_SKIPINITIALIZATION=true \
            --env PLUGINS_YOUTUBE_CLIENTS=MUSIC,ANDROID_VR,WEB,WEBEMBEDDED,TV
    fi

    docker create --name "$lavalink_name" --init --network "$network_name" --network-alias "$SERVER_ADDRESS" \
        "$@" \
        --mount "type=bind,source=$lavalink_config,target=/opt/Lavalink/application.yml,readonly" \
        "$lavalink_image" >/dev/null
    lavalink_created=true
    docker start "$lavalink_name" >/dev/null
    printf 'Waiting for Lavalink…\n' >&2
    wait_for_lavalink
fi

TOKEN=$discord_token
unset discord_token YOUTUBE_OAUTH_REFRESH_TOKEN PLUGINS_YOUTUBE_OAUTH_REFRESHTOKEN
export TOKEN SERVER_ADDRESS SERVER_PORT SERVER_PASSWORD
set -- --init --env TOKEN --env SERVER_ADDRESS --env SERVER_PORT --env SERVER_PASSWORD
if [ -n "$bot_network" ]; then
    set -- "$@" --network "$bot_network"
fi

docker create --name "$bot_name" "$@" "$image" >/dev/null
bot_created=true
unset TOKEN
docker start "$bot_name" >/dev/null
trap - 0

printf 'Bot container started in the background.\n'
printf 'Logs: docker logs -f %s\n' "$bot_name"
if [ "$lavalink_created" = true ]; then
    printf 'Stop and remove: docker rm -f %s %s && docker network rm %s\n' \
        "$bot_name" "$lavalink_name" "$network_name"
else
    printf 'Stop and remove: docker rm -f %s\n' "$bot_name"
fi
