#!/bin/bash
# Install unpublished Maven artifacts needed to build IIS-Sandbox, then
# skip the work on later CI runs when the Maven cache already has them.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

is_valid_pom() {
  local f="$1"
  [[ -f "$f" ]] || return 1
  grep -q "<project" "$f" || return 1
  ! grep -qi "<html" "$f"
}

M2_REPO="${M2_REPO:-$HOME/.m2/repository}"
export MAVEN_ARGS="-Dmaven.repo.local=$M2_REPO${MAVEN_ARGS:+ $MAVEN_ARGS}"
HAPI_PARENT="$M2_REPO/ca/uhn/hapi/fhir/hapi-fhir/8.0.0-IIS/hapi-fhir-8.0.0-IIS.pom"
HAPI_BASE_JAR="$M2_REPO/ca/uhn/hapi/fhir/hapi-fhir-base/8.0.0-IIS/hapi-fhir-base-8.0.0-IIS.jar"
NIST_JAR="$M2_REPO/gov/nist/hl7-v2-validation/1.6.8/hl7-v2-validation-1.6.8.jar"
NIST_POM="$M2_REPO/gov/nist/hl7-v2-validation/1.6.8/hl7-v2-validation-1.6.8.pom"
MQE_JAR="$M2_REPO/org/immregistries/mqe-validator/2022.9-BETA/mqe-validator-2022.9-BETA.jar"

if is_valid_pom "$HAPI_PARENT" && is_valid_pom "$NIST_POM" \
    && [[ -f "$HAPI_BASE_JAR" && -f "$NIST_JAR" && -f "$MQE_JAR" ]]; then
  echo "Cached unpublished artifacts are present; skipping source builds."
  exit 0
fi

if ! command -v jq >/dev/null 2>&1; then
  echo "jq is required to install unpublished dependencies."
  exit 1
fi

chmod +x "$ROOT/dependencies.sh" "$ROOT/scripts/install-nist-v2-validation.sh"
echo "Building unpublished dependencies from source into $M2_REPO"
./dependencies.sh build "${IIS_DEPS_DIR:-$HOME/iis-unpublished-deps}"
./scripts/install-nist-v2-validation.sh
