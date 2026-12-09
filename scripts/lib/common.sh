#!/usr/bin/env bash
# scripts/lib/common.sh — shared helpers for the operator bootstrap scripts.
#
# Bash 3.2 on purpose: macOS ships /bin/bash 3.2.57, so no associative arrays,
# no `mapfile`, no `${var,,}`, no `[[ -v ]]`. The entry script sets
# `set -euo pipefail` before sourcing this file.

if [ "${__ARCHIPELAGO_COMMON_SH:-}" = "1" ]; then
    return 0 2>/dev/null || exit 0
fi
__ARCHIPELAGO_COMMON_SH=1

: "${DRY_RUN:=0}"
: "${ASSUME_YES:=0}"
: "${AWS_PROFILE_EFF:=${AWS_PROFILE:-ArchipelagoAdmin}}"
: "${AWS_REGION_EFF:=${AWS_REGION:-us-east-2}}"

if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
    C_RESET=$'\033[0m'; C_BOLD=$'\033[1m'; C_DIM=$'\033[2m'
    C_RED=$'\033[31m'; C_GREEN=$'\033[32m'; C_YELLOW=$'\033[33m'
else
    C_RESET=''; C_BOLD=''; C_DIM=''; C_RED=''; C_GREEN=''; C_YELLOW=''
fi

say()  { printf '%s\n' "$*"; }
step() { printf '\n%s==> %s%s\n' "$C_BOLD" "$*" "$C_RESET"; }
item() { printf '    %s\n' "$*"; }
dim()  { printf '    %s%s%s\n' "$C_DIM" "$*" "$C_RESET"; }
ok()   { printf '    %sok%s   %s\n' "$C_GREEN" "$C_RESET" "$*"; }
skip() { printf '    %sskip%s %s\n' "$C_DIM" "$C_RESET" "$*"; }
warn() { printf '    %swarn%s %s\n' "$C_YELLOW" "$C_RESET" "$*" >&2; }
die()  { printf '%serror%s %s\n' "$C_RED" "$C_RESET" "$*" >&2; exit 1; }

have_cmd() { command -v "$1" >/dev/null 2>&1; }
require_cmd() { have_cmd "$1" || die "'$1' is not on PATH${2:+ ($2)}."; }

# Read-only query: always runs, even in a dry run.
q() { "$@"; }

# Mutating command: echoed, and executed only when not a dry run.
run() {
    if [ "$DRY_RUN" -eq 1 ]; then
        printf '    %s[dry-run]%s %s\n' "$C_DIM" "$C_RESET" "$*"
        return 0
    fi
    printf '    %s$%s %s\n' "$C_DIM" "$C_RESET" "$*"
    "$@"
}

# Gate every mutation. `--yes` skips the prompt; a dry run never prompts.
confirm() {
    [ "$DRY_RUN" -eq 1 ] && return 0
    [ "$ASSUME_YES" -eq 1 ] && return 0
    printf '\n%s\nProceed? [y/N] ' "$1"
    read -r _archipelago_reply || die "no answer: aborted"
    case "$_archipelago_reply" in
        y|Y|yes|YES) return 0 ;;
        *) die "aborted by operator" ;;
    esac
}

# Every AWS call goes through the one resolved identity: nothing account-shaped
# is ever written into the repo (D30).
awsq() { aws --profile "$AWS_PROFILE_EFF" --region "$AWS_REGION_EFF" "$@"; }

# `/hostedzone/Z123…` -> `Z123…`
strip_zone_id() { printf '%s\n' "$1" | sed 's#^/hostedzone/##'; }

# Print stdin one indented, dimmed line at a time (lists of NS records, file blocks).
each_line() { while read -r _archipelago_line; do if [ -n "$_archipelago_line" ]; then dim "  ${_archipelago_line}"; fi; done; }

# Sorted, deduplicated, trailing-dot-stripped host list (NS records).
clean_hosts() { tr '\t' '\n' | sed 's/\.$//' | sed 's/[[:space:]]*$//' | sed '/^$/d' | sed '/^None$/d' | sort -u; }
