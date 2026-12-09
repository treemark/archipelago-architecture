#!/usr/bin/env bash
# scripts/dev-setup.sh — machine-local setup for the archipelago Pulumi workflow
# (runbook MP3/MP4/MP6). Verifies the toolchain, the SSO profile, seeds
# `~/.gradle/gradle.properties` with identity overrides, and logs the Pulumi CLI
# in to the derived S3 backend.
#
# Never writes a secret and never writes an account id into the repo (D30/D32):
# every value is either derived at run time or left commented for the operator.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
# shellcheck source=lib/common.sh
. "${SCRIPT_DIR}/lib/common.sh"

ENV=dev
BOOTSTRAP_PROJECT=:examples:pulumi-smoke
ACCOUNT_ASSERT=''
SSO_LOGIN=0
SKIP_LOGIN=0

usage() {
    cat <<'EOF'
scripts/dev-setup.sh — machine-local setup for the Pulumi workflow (MP3/MP4/MP6).

Steps
  1. toolchain: java 21, node 22, pnpm, pulumi >= 3.100, awscli v2, docker, gradlew
  2. SSO profile: sso_session / sso_account_id / sso_role_name / region
  3. gradle.properties: seed the identity overrides, chmod 600 (never secrets)
  4. pulumi login: delegates to <project>:pulumiLogin, then `pulumi whoami`

Options
  --env <label>               environment label, D33   (default: dev)
  --profile <name>            AWS profile               (default: $AWS_PROFILE or ArchipelagoAdmin)
  --region <region>           AWS region                (default: $AWS_REGION or us-east-2)
  --bootstrap-project <path>  Gradle project carrying   (default: :examples:pulumi-smoke)
                              `pulumiLogin`
  --account-id <id>           assertion only: fail when the identity differs (D30)
  --sso-login                 run `aws sso login` first (interactive browser)
  --skip-login                do not run the pulumiLogin task
  -n, --dry-run               print every write, perform none
  -y, --yes                   skip confirmations
  -h, --help                  this text
EOF
}

while [ $# -gt 0 ]; do
    case "$1" in
        --env)                ENV="${2:?--env needs a value}"; shift 2 ;;
        --profile)            AWS_PROFILE_EFF="${2:?--profile needs a value}"; shift 2 ;;
        --region)             AWS_REGION_EFF="${2:?--region needs a value}"; shift 2 ;;
        --bootstrap-project)  BOOTSTRAP_PROJECT="${2:?--bootstrap-project needs a value}"; shift 2 ;;
        --account-id)         ACCOUNT_ASSERT="${2:?--account-id needs a value}"; shift 2 ;;
        --sso-login)          SSO_LOGIN=1; shift ;;
        --skip-login)         SKIP_LOGIN=1; shift ;;
        --dry-run|-n)         DRY_RUN=1; shift ;;
        --yes|-y)             ASSUME_YES=1; shift ;;
        --help|-h)            usage; exit 0 ;;
        *)                    die "unknown option '$1' (try --help)" ;;
    esac
done

GRADLE_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}"
GRADLE_PROPS="${GRADLE_DIR}/gradle.properties"

version_at_least() { # $1 = actual "3.278.0", $2 = major, $3 = minor
    local maj min
    maj="$(printf '%s' "$1" | sed 's/^v//' | cut -d. -f1)"
    min="$(printf '%s' "$1" | sed 's/^v//' | cut -d. -f2)"
    case "$maj$min" in *[!0-9]*) return 1 ;; esac
    [ "$maj" -gt "$2" ] && return 0
    [ "$maj" -eq "$2" ] && [ "$min" -ge "$3" ] && return 0
    return 1
}

# --------------------------------------------------------------- 1. toolchain
step "Toolchain (README table: Java 21, Node 22, pnpm 9.5, Gradle 8.14)"
have_cmd java || die "java is not on PATH (runbook MP4)"
java_raw="$(java -version 2>&1 | head -1)"
java_maj="$(printf '%s\n' "$java_raw" | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -1)"
if [ "${java_maj:-0}" -ge 21 ]; then ok "java ${java_maj}"; else warn "java ${java_maj:-?} — the build expects 21 (${java_raw})"; fi

if have_cmd node; then
    node_maj="$(node --version | sed 's/^v//' | cut -d. -f1)"
    if [ "${node_maj:-0}" -ge 22 ]; then ok "node v${node_maj}"; else warn "node v${node_maj} — the build expects 22"; fi
else
    warn "node is not on PATH — only needed for the React tiers"
fi
if have_cmd pnpm; then ok "pnpm $(pnpm --version)"; else warn "pnpm is not on PATH (expected 9.5)"; fi

have_cmd pulumi || die "pulumi is not on PATH (runbook MP4: brew install pulumi)"
pulumi_raw="$(pulumi version 2>/dev/null | head -1 | tr -d '\n')"
if version_at_least "$pulumi_raw" 3 100; then ok "pulumi ${pulumi_raw}"; else die "pulumi ${pulumi_raw} is older than 3.100 (runbook MP4)"; fi

have_cmd aws || die "awscli is not on PATH (runbook MP4)"
aws_raw="$(aws --version 2>&1 | sed 's/ .*//')"
case "$aws_raw" in
    aws-cli/2*) ok "awscli ${aws_raw}" ;;
    *) warn "awscli ${aws_raw} — v2 is expected" ;;
esac

if have_cmd docker; then
    if docker info >/dev/null 2>&1; then ok "docker daemon reachable"; else warn "docker is installed but the daemon is not running (needed from M2 on)"; fi
else
    warn "docker is not on PATH (needed from M2 on)"
fi
[ -x "${REPO_ROOT}/gradlew" ] && ok "gradlew present" || die "missing ${REPO_ROOT}/gradlew"

# ------------------------------------------------------------ 2. SSO profile
step "SSO profile (MP2/MP3)"
TODAY="$(date +%Y-%m-%d)"
profile_cfg() { aws configure get "$1" --profile "$AWS_PROFILE_EFF" 2>/dev/null || true; }
SSO_SESSION="$(profile_cfg sso_session)"
SSO_ACCOUNT="$(profile_cfg sso_account_id)"
SSO_ROLE="$(profile_cfg sso_role_name)"
PROFILE_REGION="$(profile_cfg region)"
if [ -n "$SSO_SESSION" ] || [ -n "$SSO_ROLE" ]; then
    ok "profile ${AWS_PROFILE_EFF}: session=${SSO_SESSION:-<inline>} role=${SSO_ROLE:-?} account=${SSO_ACCOUNT:-?} region=${PROFILE_REGION:-<unset>}"
else
    warn "no SSO configuration for profile ${AWS_PROFILE_EFF} — add this to ~/.aws/config (MP2):"
    dim "[profile ${AWS_PROFILE_EFF}]"
    dim "sso_session = archipelago"
    dim "sso_account_id = <account-id>"
    dim "sso_role_name = AdministratorAccess"
    dim "region = ${AWS_REGION_EFF}"
    dim "[sso-session archipelago]"
    dim "sso_start_url = https://<your-start-url>.awsapps.com/start"
    dim "sso_region = ${AWS_REGION_EFF}"
    dim "sso_registration_scopes = sso:account:access"
fi

if [ "$SSO_LOGIN" -eq 1 ]; then
    confirm "Run 'aws sso login --profile ${AWS_PROFILE_EFF}' (opens a browser)?"
    run aws sso login --profile "$AWS_PROFILE_EFF" || die "aws sso login failed"
fi

ACCOUNT_ID=''
if IDENTITY="$(awsq sts get-caller-identity --query '[Account,Arn]' --output text 2>/dev/null)"; then
    ACCOUNT_ID="$(printf '%s\n' "$IDENTITY" | awk '{print $1}')"
    CALLER_ARN="$(printf '%s\n' "$IDENTITY" | awk '{print $2}')"
    case "$CALLER_ARN" in
        *:root) die "the profile resolves to the account root identity (MP1 / D30)" ;;
    esac
    if [ -n "$ACCOUNT_ASSERT" ] && [ "$ACCOUNT_ASSERT" != "$ACCOUNT_ID" ]; then
        die "--account-id ${ACCOUNT_ASSERT} but the identity resolves to ${ACCOUNT_ID} (D30 assertion)"
    fi
    ok "identity ${CALLER_ARN}"
else
    warn "no live SSO session — run: aws sso login --profile ${AWS_PROFILE_EFF} (MP3)"
fi

# -------------------------------------------------------- 3. gradle.properties
step "Gradle user properties (${GRADLE_PROPS})"
seed_block="$(cat <<EOF
# --- archipelago bootstrap (scripts/dev-setup.sh ${TODAY}); machine-local, chmod 600 ---
# Identity is derived from the toolchain (D30); uncomment only to pin overrides.
# archipelago.aws.profile=${AWS_PROFILE_EFF}
# archipelago.aws.region=${AWS_REGION_EFF}
# archipelago.pulumi.state-backend=s3://archipelago-pulumi-state-${ACCOUNT_ID:-<account>}-${ENV}?region=${AWS_REGION_EFF}
# archipelago.pulumi.autoProvision=true
EOF
)"
if [ -f "$GRADLE_PROPS" ] && grep -qE '^[#[:space:]]*archipelago\.(aws|pulumi)\.' "$GRADLE_PROPS"; then
    ok "archipelago overrides already present — left untouched"
elif [ "$DRY_RUN" -eq 1 ]; then
    item "[dry-run] append to ${GRADLE_PROPS}:"
    printf '%s\n' "$seed_block" | each_line
    item "[dry-run] chmod 600 ${GRADLE_PROPS}"
else
    mkdir -p "$GRADLE_DIR"
    printf '%s\n' "$seed_block" >> "$GRADLE_PROPS"
    chmod 600 "$GRADLE_PROPS"
    ok "seeded ${GRADLE_PROPS} (chmod 600) — every line commented, no secrets (D30/D32)"
fi

# ----------------------------------------------------------- 4. pulumi login
step "Pulumi login — delegated to ${BOOTSTRAP_PROJECT}:pulumiLogin (MP6)"
if [ "$SKIP_LOGIN" -eq 1 ]; then
    skip "skipped by --skip-login"
elif [ "$DRY_RUN" -eq 1 ]; then
    item "[dry-run] ./gradlew ${BOOTSTRAP_PROJECT}:pulumiLogin -Penv=${ENV} \\"
    item "             -Parchipelago.aws.profile=${AWS_PROFILE_EFF} -Parchipelago.aws.region=${AWS_REGION_EFF}"
else
    ( cd "$REPO_ROOT" && ./gradlew "${BOOTSTRAP_PROJECT}:pulumiLogin" \
        "-Penv=${ENV}" \
        "-Parchipelago.aws.profile=${AWS_PROFILE_EFF}" \
        "-Parchipelago.aws.region=${AWS_REGION_EFF}" )
    if pulumi whoami >/dev/null 2>&1; then
        ok "pulumi whoami: $(pulumi whoami 2>/dev/null | head -1) (backend: $(pulumi whoami --verbose 2>/dev/null | sed -n 's/^Backend URL: //p' | head -1))"
    else
        warn "pulumi whoami failed — check 'pulumi login' output above (MP6)"
    fi
fi

# --------------------------------------------------------------- 5. wrap-up
step "Done"
say "  Nothing was written to the repo: identity stays derived (D30), secrets stay in KMS (D32)."
say ""
say "  Next:"
say "    ./scripts/aws-bootstrap.sh --env ${ENV}   # state backend + apex zone + MP10 checks"
say "    examples/pacific-atoll/dev-proxy/mkcert.sh  # only for the HTTPS dev proxy"

