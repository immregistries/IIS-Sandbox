#!/bin/bash
# Build and install gov.nist:hl7-v2-validation:1.6.8 (and its unpublished
# transitives) into the local Maven repository. These used to be downloaded
# from hit-nexus.nist.gov, which now redirects to an HTML page.
set -euo pipefail

M2_REPO="${M2_REPO:-$HOME/.m2/repository}"
export MAVEN_ARGS="-Dmaven.repo.local=$M2_REPO${MAVEN_ARGS:+ $MAVEN_ARGS}"
WORKDIR="${IIS_DEPS_DIR:-$HOME/iis-unpublished-deps}"
mkdir -p "$WORKDIR"
cd "$WORKDIR"

is_valid_pom() {
  local f="$1"
  [[ -f "$f" ]] || return 1
  grep -q "<project" "$f" || return 1
  ! grep -qi "<html" "$f"
}

if is_valid_pom "$M2_REPO/gov/nist/hl7-v2-validation/1.6.8/hl7-v2-validation-1.6.8.pom" \
    && [[ -f "$M2_REPO/gov/nist/hl7-v2-validation/1.6.8/hl7-v2-validation-1.6.8.jar" ]]; then
  echo "hl7-v2-validation 1.6.8 already installed; skipping."
  exit 0
fi

MVN_REPO_FLAG="-Dmaven.repo.local=$M2_REPO"

# xml-util 2.1.0 is not tagged in usnistgov/xml-util. The published jar is
# vendored in the public CDCgov/lib-hl7v2-nist-validator repository.
XML_BASE="https://raw.githubusercontent.com/CDCgov/lib-hl7v2-nist-validator/main/lib/gov/nist/xml-util/2.1.0"
XML_DIR="$WORKDIR/xml-util-2.1.0"
mkdir -p "$XML_DIR"
if ! is_valid_pom "$M2_REPO/gov/nist/xml-util/2.1.0/xml-util-2.1.0.pom" \
    || [[ ! -f "$M2_REPO/gov/nist/xml-util/2.1.0/xml-util-2.1.0.jar" ]]; then
  echo "Installing gov.nist:xml-util:2.1.0"
  curl -fsSL -o "$XML_DIR/xml-util-2.1.0.pom" "$XML_BASE/xml-util-2.1.0.pom"
  curl -fsSL -o "$XML_DIR/xml-util-2.1.0.jar" "$XML_BASE/xml-util-2.1.0.jar"
  mvn -B $MVN_REPO_FLAG install:install-file \
    -Dfile="$XML_DIR/xml-util-2.1.0.jar" \
    -DpomFile="$XML_DIR/xml-util-2.1.0.pom"
fi

# validation-report 1.1.1 was published to NIST Nexus but was never tagged.
# 1.1.0 is the closest source release, so install it as 1.1.1 for resolution.
if ! is_valid_pom "$M2_REPO/com/github/hl7-tools/validation-report/1.1.1/validation-report-1.1.1.pom" \
    || [[ ! -f "$M2_REPO/com/github/hl7-tools/validation-report/1.1.1/validation-report-1.1.1.jar" ]]; then
  echo "Installing com.github.hl7-tools:validation-report:1.1.1 from the 1.1.0 source tag"
  if [[ ! -d "$WORKDIR/validation-report" ]]; then
    git clone --depth 1 --branch 1.1.0 https://github.com/usnistgov/validation-report.git "$WORKDIR/validation-report"
  fi
  (
    cd "$WORKDIR/validation-report"
    git checkout 1.1.0
    sed -i '0,/<version>1.1.0<\/version>/s//<version>1.1.1<\/version>/' pom.xml
    mvn -B $MVN_REPO_FLAG -DskipTests install
  )
fi

# hl7-v2-schemas 1.6.1 has no git tag; 77d60016c8 is the commit that set
# the POM version to 1.6.1.
if ! is_valid_pom "$M2_REPO/gov/nist/hit/hl7-v2-schemas/1.6.1/hl7-v2-schemas-1.6.1.pom" \
    || [[ ! -f "$M2_REPO/gov/nist/hit/hl7-v2-schemas/1.6.1/hl7-v2-schemas-1.6.1.jar" ]]; then
  echo "Installing gov.nist.hit:hl7-v2-schemas:1.6.1"
  if [[ ! -d "$WORKDIR/hl7-v2-schemas" ]]; then
    git clone https://github.com/usnistgov/hl7-v2-schemas.git "$WORKDIR/hl7-v2-schemas"
  fi
  (
    cd "$WORKDIR/hl7-v2-schemas"
    git fetch --all --tags
    git checkout 77d60016c8
    mvn -B $MVN_REPO_FLAG -DskipTests install
  )
fi

V2_SHA="e0eb6c0f63875f440608ca1db35201b2b96c37ed"
echo "Building usnistgov/v2-validation at $V2_SHA (v1.6.8)"
if [[ ! -d "$WORKDIR/v2-validation" ]]; then
  git clone https://github.com/usnistgov/v2-validation.git "$WORKDIR/v2-validation"
fi
(
  cd "$WORKDIR/v2-validation"
  git fetch --all --tags
  git checkout "$V2_SHA"
  # Do not resolve artifacts from hit-nexus; it currently returns HTML.
  sed -i '/HIT Nexus/d' project/Dependencies.scala
  if ! command -v sbt >/dev/null 2>&1; then
    echo "sbt is required to build usnistgov/v2-validation"
    exit 1
  fi
  export SBT_OPTS="${SBT_OPTS:--Xmx2G}"
  if [[ "$M2_REPO" != "$HOME/.m2/repository" ]]; then
    mkdir -p "$(dirname "$M2_REPO")"
    # publishM2 writes to $HOME/.m2/repository; use a temporary HOME only if needed.
    if [[ ! -e "$HOME/.m2/repository" ]]; then
      mkdir -p "$HOME/.m2"
      ln -s "$M2_REPO" "$HOME/.m2/repository"
    fi
  fi
  sbt --batch -Dsbt.log.noformat=true publishM2
)
