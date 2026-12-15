#!/usr/bin/env bash
# scripts/aws-bootstrap.sh — idempotent, create-only bootstrap of the
# account-level AWS elements that Pulumi cannot own (runbook MP1–MP10).
#
# Delegation boundary (deliberate): the per-env state bucket + KMS alias are
# provisioned by `<project>:pulumiBootstrapState` (D36) — one implementation, not
# two. This script owns the apex Route53 zone (D38: Pulumi declares
# `hostedZone.create=false` and only looks it up by name), the ECR repositories
# (D39: account-level, one per app, listed in `lib/ecr-repos.txt`) and the IAM
# task-role template (D48: trust policy only, no permissions, listed in
# `lib/task-roles.txt`), verifies the registrar delegation (MP9), audits the
# pre-D33 bucket, and never deletes anything.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
# shellcheck source=lib/common.sh
. "${SCRIPT_DIR}/lib/common.sh"

ENV=dev
DOMAIN=archipelago-architecture.com
BOOTSTRAP_PROJECT=:examples:pulumi-smoke
SKIP_STATE=0
SKIP_ZONE=0
SKIP_REPOS=0
REPOS_FILE="${SCRIPT_DIR}/lib/ecr-repos.txt"
SKIP_TASK_ROLES=0
TASK_ROLES_FILE="${SCRIPT_DIR}/lib/task-roles.txt"
ACCOUNT_ASSERT=''
ACCOUNT_ID=''
ZONE_ID=''

usage() {
    cat <<'EOF'
scripts/aws-bootstrap.sh — bootstrap the account-level AWS elements that
Pulumi cannot own (runbook MP1–MP10). Create-only: nothing is ever deleted.

Steps
  1. preflight: aws, pulumi, gradlew, git
  2. identity: derived from the environment, root refused (D30)
  3. state backend: delegates to <project>:pulumiBootstrapState (D36)
  4. hosted zone: reuse by name, or create with the bootstrap tags (D38)
     + delegation: compare the zone's NS with what the internet serves (MP9)
  5. ECR repositories: create the apps' repos from lib/ecr-repos.txt (D39)
  6. IAM task-role template: trust policy only, no permissions (D48)
  7. legacy bucket: report the pre-D33 state bucket (never touched)
  8. verification: NS, apex SOA, ACM counts in both regions (MP10)

Options
  --env <label>               environment label, D33      (default: dev)
  --domain <apex>             apex domain                 (default: archipelago-architecture.com)
  --profile <name>            AWS profile                 (default: $AWS_PROFILE or ArchipelagoAdmin)
  --region <region>           AWS region                  (default: $AWS_REGION or us-east-2)
  --bootstrap-project <path>  Gradle project carrying    (default: :examples:pulumi-smoke)
                              `pulumiBootstrapState`
  --repos-file <path>         ECR repo manifest           (default: scripts/lib/ecr-repos.txt)
  --task-roles-file <path>    IAM role-template manifest  (default: scripts/lib/task-roles.txt)
  --account-id <id>           assertion only: fail when the identity differs (D30)
  --skip-state                do not touch the state backend
  --skip-zone                 do not touch the hosted zone
  --skip-repos                do not touch ECR repositories
  --skip-task-roles           do not touch the IAM role template
  -n, --dry-run               print every mutation, execute none
  -y, --yes                   skip the per-mutation confirmation
  -h, --help                  this text
EOF
}

while [ $# -gt 0 ]; do
    case "$1" in
        --env)                ENV="${2:?--env needs a value}"; shift 2 ;;
        --domain)             DOMAIN="${2:?--domain needs a value}"; shift 2 ;;
        --profile)            AWS_PROFILE_EFF="${2:?--profile needs a value}"; shift 2 ;;
        --region)             AWS_REGION_EFF="${2:?--region needs a value}"; shift 2 ;;
        --bootstrap-project)  BOOTSTRAP_PROJECT="${2:?--bootstrap-project needs a value}"; shift 2 ;;
        --repos-file)         REPOS_FILE="${2:?--repos-file needs a value}"; shift 2 ;;
        --task-roles-file)    TASK_ROLES_FILE="${2:?--task-roles-file needs a value}"; shift 2 ;;
        --account-id)         ACCOUNT_ASSERT="${2:?--account-id needs a value}"; shift 2 ;;
        --skip-state)         SKIP_STATE=1; shift ;;
        --skip-zone)          SKIP_ZONE=1; shift ;;
        --skip-repos)         SKIP_REPOS=1; shift ;;
        --skip-task-roles)    SKIP_TASK_ROLES=1; shift ;;
        --dry-run|-n)         DRY_RUN=1; shift ;;
        --yes|-y)             ASSUME_YES=1; shift ;;
        --help|-h)            usage; exit 0 ;;
        *)                    die "unknown option '$1' (try --help)" ;;
    esac
done

DOMAIN="$(printf '%s' "$DOMAIN" | sed 's/\.$//')"

# tab-separated `--output text` -> one de-prefixed zone id per line
clean_ids() { tr '\t' '\n' | sed 's#^/hostedzone/##' | sed '/^$/d' | sed '/^None$/d'; }
count_lines() { printf '%s' "$1" | grep -c . || true; }

list_zone_ids() {
    awsq route53 list-hosted-zones-by-name --dns-name "$DOMAIN" --max-items 100 \
        --query "HostedZones[?Name=='${DOMAIN}.'].Id" --output text | clean_ids
}

list_zone_refs() {
    awsq route53 list-hosted-zones-by-name --dns-name "$DOMAIN" --max-items 100 \
        --query "HostedZones[?Name=='${DOMAIN}.'].CallerReference" --output text \
        | tr '\t' '\n' | sed '/^$/d' | sed '/^None$/d'
}

zone_name_servers() {
    awsq route53 get-hosted-zone --id "$1" --query 'DelegationSet.NameServers' --output text | clean_hosts
}

# A gTLD answers a delegation query in the AUTHORITY section (ANSWER: 0), so
# `dig +short` prints nothing there: ask for the authority section explicitly.
tld_name_servers() {
    case "$DOMAIN" in
        *.com|*.net|*.org) ;;
        *) return 0 ;;
    esac
    dig +norecurse +noall +authority NS "$DOMAIN" @a.gtld-servers.net 2>/dev/null \
        | awk '$4 == "NS" { print $5 }' | sed 's/\.$//' | clean_hosts
}

# ---------------------------------------------------------------- 1. preflight
step "Preflight"
require_cmd aws "runbook MP4"
require_cmd pulumi "runbook MP4"
require_cmd git "runbook MP4"
[ -x "${REPO_ROOT}/gradlew" ] || die "missing ${REPO_ROOT}/gradlew (run from a clone of the repo)"
item "aws     $(aws --version 2>&1 | sed 's/ .*//')"
item "pulumi  $(pulumi version 2>/dev/null | head -1)"
item "repo    ${REPO_ROOT}"

# ----------------------------------------------------------------- 2. identity
step "Identity (D30: derived from the toolchain, never committed)"
IDENTITY="$(awsq sts get-caller-identity --query '[Account,Arn]' --output text)" \
    || die "aws sts get-caller-identity failed — is the SSO session live? (runbook MP3)"
ACCOUNT_ID="$(printf '%s\n' "$IDENTITY" | awk '{print $1}')"
CALLER_ARN="$(printf '%s\n' "$IDENTITY" | awk '{print $2}')"
[ -n "$ACCOUNT_ID" ] || die "could not read the account id from sts"
case "$CALLER_ARN" in
    *:root) die "refusing to bootstrap with the account root identity (runbook MP1 / D30)" ;;
esac
if [ -n "$ACCOUNT_ASSERT" ] && [ "$ACCOUNT_ASSERT" != "$ACCOUNT_ID" ]; then
    die "--account-id ${ACCOUNT_ASSERT} but the identity resolves to ${ACCOUNT_ID} (D30 assertion)"
fi
item "account  ${ACCOUNT_ID}"
item "caller   ${CALLER_ARN}"
item "region   ${AWS_REGION_EFF}   profile ${AWS_PROFILE_EFF}"

# ------------------------------------------------------------ 3. state backend
step "Pulumi state backend — delegated to ${BOOTSTRAP_PROJECT}:pulumiBootstrapState (D36)"
if [ "$SKIP_STATE" -eq 1 ]; then
    skip "skipped by --skip-state"
elif [ "$DRY_RUN" -eq 1 ]; then
    item "[dry-run] ./gradlew ${BOOTSTRAP_PROJECT}:pulumiBootstrapState -Penv=${ENV} \\"
    item "             -Parchipelago.aws.profile=${AWS_PROFILE_EFF} -Parchipelago.aws.region=${AWS_REGION_EFF}"
    item "probing, then creating idempotently: bucket archipelago-pulumi-state-<account>-${ENV}"
    item "                                     + alias/archipelago/pulumi-state-${ENV}"
else
    state_log="$(mktemp -t archipelago-bootstrap)"
    ( cd "$REPO_ROOT" && ./gradlew "${BOOTSTRAP_PROJECT}:pulumiBootstrapState" \
        "-Penv=${ENV}" \
        "-Parchipelago.aws.profile=${AWS_PROFILE_EFF}" \
        "-Parchipelago.aws.region=${AWS_REGION_EFF}" ) 2>&1 | tee "$state_log"
    grep -E '\[pulumi\] (state backend|secrets provider):' "$state_log" | while read -r line; do
        item "$line"
    done
    rm -f "$state_log"
    ok "state backend complete (nothing deleted; retiring an env is manual — D36)"
fi

# -------------------------------------------------------------- 4. hosted zone
step "Hosted zone ${DOMAIN} (D38: Pulumi declares create=false — this script owns creation)"
if [ "$SKIP_ZONE" -eq 1 ]; then
    skip "skipped by --skip-zone"
else
    ZONE_IDS="$(list_zone_ids)"
    ZONE_COUNT="$(count_lines "$ZONE_IDS")"
    if [ "$ZONE_COUNT" -ge 2 ]; then
        warn "${ZONE_COUNT} zones share the name ${DOMAIN}. — D38's by-name lookup is ambiguous"
        item "zone ids:"
        printf '%s\n' "$ZONE_IDS" | each_line
        item "caller references:"
        list_zone_refs | each_line
        die "refusing to continue; delete the duplicates by hand (this script never deletes)"
    elif [ "$ZONE_COUNT" -eq 1 ]; then
        ZONE_ID="$(printf '%s\n' "$ZONE_IDS" | head -1)"
        ok "found zone ${ZONE_ID} — reused (Pulumi looks it up by name and never owns it)"
    else
        item "no zone named ${DOMAIN}. exists in account ${ACCOUNT_ID}"
        confirm "Create hosted zone ${DOMAIN} in ${ACCOUNT_ID} (${AWS_REGION_EFF})?"
        if [ "$DRY_RUN" -eq 1 ]; then
            item "[dry-run] aws route53 create-hosted-zone --name ${DOMAIN} \\"
            item "             --caller-reference archipelago-bootstrap-<timestamp>"
            item "[dry-run] aws route53 change-tags-for-resource --resource-type hostedzone \\"
            item "             --resource-id <new-zone> --add-tags archipelago:platform=…"
            ZONE_ID=''
        else
            ZONE_ID="$(awsq route53 create-hosted-zone --name "$DOMAIN" \
                --caller-reference "archipelago-bootstrap-$(date +%Y%m%d%H%M%S)" \
                --hosted-zone-config '{"Comment":"apex zone, operator bootstrap (D38); Pulumi declares hostedZone.create=false"}' \
                --query 'HostedZone.Id' --output text | clean_ids)" \
                || die "aws route53 create-hosted-zone failed"
            [ -n "$ZONE_ID" ] || die "create-hosted-zone returned no zone id"
            ok "created zone ${ZONE_ID}"
        fi
    fi

    # Idempotent tag upsert — the only drift this script repairs.
    if [ -n "${ZONE_ID:-}" ]; then
        item "tags: archipelago:platform=archipelago-platform-${ENV} domain=apex managed-by=manual-bootstrap"
        run awsq route53 change-tags-for-resource --resource-type hostedzone \
            --resource-id "$ZONE_ID" \
            --add-tags "Key=archipelago:platform,Value=archipelago-platform-${ENV}" \
                       "Key=archipelago:domain,Value=apex" \
                       "Key=archipelago:managed-by,Value=manual-bootstrap" \
            --query 'ChangeInfo.Id' --output text
    fi

    # MP9 guardrail: creating a zone does not move traffic — the registrar does.
    # Read-only, so it also runs under --dry-run.
    if [ -n "${ZONE_ID:-}" ]; then
        ZONE_NS="$(zone_name_servers "$ZONE_ID")"
        item "zone NS — register these at the registrar (MP9):"
        printf '%s\n' "$ZONE_NS" | each_line
        if ! have_cmd dig; then
            warn "dig is not on PATH: cannot compare the live delegation (check MP9 by hand)"
        else
            LIVE_NS="$(dig +short NS "$DOMAIN" @8.8.8.8 2>/dev/null | clean_hosts || true)"
            if [ -z "$LIVE_NS" ]; then
                warn "the internet serves no NS for ${DOMAIN} yet — delegation (MP9) is not installed"
            elif [ "$LIVE_NS" = "$ZONE_NS" ]; then
                ok "live delegation (8.8.8.8) matches this zone"
            else
                warn "live delegation does NOT match this zone — MP9 at the registrar decides traffic"
                item "served today:"
                printf '%s\n' "$LIVE_NS" | each_line
                item "this zone:"
                printf '%s\n' "$ZONE_NS" | each_line
            fi
        fi
    fi
fi

# --------------------------------------------------------- 5. ECR repositories
step "ECR repositories (D39: account-level, one per app — this script owns creation)"
if [ "$SKIP_REPOS" -eq 1 ]; then
    skip "skipped by --skip-repos"
elif [ ! -f "$REPOS_FILE" ]; then
    warn "no repo manifest at ${REPOS_FILE} — nothing to create (see scripts/lib/ecr-repos.txt)"
else
    REGISTRY="${ACCOUNT_ID}.dkr.ecr.${AWS_REGION_EFF}.amazonaws.com"
    item "registry ${REGISTRY}"
    item "manifest ${REPOS_FILE}"
    repos_total=0
    repos_new=0
    # fd 3: `confirm` reads stdin, so the loop must not consume the manifest.
    while read -r repo <&3; do
        case "$repo" in ''|'#'*) continue ;; esac
        repos_total=$((repos_total + 1))
        repo_found="$(awsq ecr describe-repositories --repository-names "$repo" \
            --query 'repositories[0].repositoryName' --output text 2>/dev/null || true)"
        if [ -n "$repo_found" ] && [ "$repo_found" != "None" ]; then
            ok "exists   ${repo}"
        else
            repos_new=$((repos_new + 1))
            item "missing  ${repo}"
            confirm "Create ECR repository ${repo} in ${ACCOUNT_ID} (${AWS_REGION_EFF})?"
            run awsq ecr create-repository --repository-name "$repo" \
                --image-scanning-configuration scanOnPush=true \
                --image-tag-mutability IMMUTABLE \
                --query 'repository.repositoryUri' --output text
        fi
    done 3< "$REPOS_FILE"
    item "${repos_total} repo(s) in the manifest, ${repos_new} created this run"
    if [ "$repos_new" -gt 0 ] && [ "$DRY_RUN" -eq 0 ]; then
        item "publish with: ./gradlew <container-project>:dockerPublishImage (D40: IMMUTABLE tags)"
    fi
fi

# --------------------------------------------------- 6. IAM task-role template
step "IAM task-role template (D48: trust policy only, no permissions)"
TASK_TEMPLATE_TRUST='{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ecs-tasks.amazonaws.com"},"Action":"sts:AssumeRole"}]}'
if [ "$SKIP_TASK_ROLES" -eq 1 ]; then
    skip "skipped by --skip-task-roles"
elif [ ! -f "$TASK_ROLES_FILE" ]; then
    warn "no task-role manifest at ${TASK_ROLES_FILE} — nothing to create (see scripts/lib/task-roles.txt)"
else
    task_total=0
    task_new=0
    while read -r role <&3; do
        case "$role" in ''|'#'*) continue ;; esac
        task_total=$((task_total + 1))
        role_found="$(awsq iam get-role --role-name "$role" \
            --query 'Role.RoleName' --output text 2>/dev/null || true)"
        if [ -n "$role_found" ] && [ "$role_found" != "None" ]; then
            ok "exists   ${role}"
        else
            task_new=$((task_new + 1))
            item "missing  ${role}"
            confirm "Create IAM role template ${role} in ${ACCOUNT_ID} (trust policy only, no permissions)?"
            run awsq iam create-role --role-name "$role" \
                --assume-role-policy-document "$TASK_TEMPLATE_TRUST" \
                --description "account-level task-role template (D48); trust policy only, no permissions" \
                --query 'Role.Arn' --output text
        fi
    done 3< "$TASK_ROLES_FILE"
    item "${task_total} task-role template(s) in the manifest, ${task_new} created this run"
fi

# ------------------------------------------------------------ 7. legacy bucket
step "Legacy state bucket audit (report only — D36 never deletes state)"
LEGACY_BUCKET="archipelago-pulumi-state-${ACCOUNT_ID}"
if awsq s3api head-bucket --bucket "$LEGACY_BUCKET" >/dev/null 2>&1; then
    LEGACY_COUNT="$(awsq s3api list-objects-v2 --bucket "$LEGACY_BUCKET" --prefix '.pulumi/' \
        --max-keys 1000 --query 'KeyCount' --output text 2>/dev/null || printf '?')"
    warn "pre-D33 bucket ${LEGACY_BUCKET} still exists (${LEGACY_COUNT} objects under .pulumi/)"
    item "reachable only through -Parchipelago.pulumi.state-backend; retire it by hand once empty"
else
    ok "no pre-D33 bucket (${LEGACY_BUCKET})"
fi

# ----------------------------------------------------------- 8. verification
step "Verification (MP10)"
if have_cmd dig; then
    item "NS 8.8.8.8  : $(dig +short NS "$DOMAIN" @8.8.8.8 2>/dev/null | clean_hosts | tr '\n' ' ')"
    item "NS 1.1.1.1  : $(dig +short NS "$DOMAIN" @1.1.1.1 2>/dev/null | clean_hosts | tr '\n' ' ')"
    item "SOA 8.8.8.8 : $(dig +short SOA "$DOMAIN" @8.8.8.8 2>/dev/null | head -1)"
    TLD_NS="$(tld_name_servers | tr '\n' ' ')"
    item "NS at TLD   : ${TLD_NS:-<none>}   (authority section; 172800 TTL, caches lag up to two days)"
else
    skip "dig not on PATH — DNS half of MP10 skipped"
fi
for acm_region in us-east-1 "$AWS_REGION_EFF"; do
    acm_count="$(awsq acm list-certificates --region "$acm_region" \
        --query 'length(CertificateSummaryList)' --output text 2>/dev/null || printf '?')"
    if [ "$acm_count" = "0" ]; then
        item "ACM ${acm_region}: 0 certificates (expected until M3 issues them)"
    else
        item "ACM ${acm_region}: ${acm_count} certificate(s)"
    fi
done

# ---------------------------------------------------------------- 9. wrap-up
step "Done"
if [ "$DRY_RUN" -eq 1 ]; then
    say "  Dry run: nothing was created. Re-run without --dry-run to apply."
else
    say "  Nothing was deleted. Retiring an environment or a zone stays a manual decision (D36)."
fi
say ""
say "  Next:"
say "    ./scripts/dev-setup.sh --env ${ENV}    # machine-local identity + pulumi login"
say "    MP1/MP2 (account, Identity Center) and MP9 (registrar NS) stay manual — console only."

