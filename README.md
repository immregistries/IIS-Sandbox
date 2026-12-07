# IIS Sandbox with Hapi Fhir Jpa Database
Based on Hapi fhir Jpa starter and IIS Sandbox.

## Java version

JDK 17

## Dependencies

This project relies on artifacts that are not published to Maven Central.
The GitHub repositories for most of them are listed in `dependencies.json`.
The custom HAPI FHIR parent (`ca.uhn.hapi.fhir:hapi-fhir:8.0.0-IIS`) is one
of those; GitHub Actions installs it (and the other unpublished artifacts)
from source before running the build.

Install them locally with:

```bash
mkdir ../temp-dependencies
./dependencies.sh build ../temp-dependencies
./scripts/install-nist-v2-validation.sh
```

`install-nist-v2-validation.sh` also needs `sbt`. It builds
`gov.nist:hl7-v2-validation:1.6.8` from [usnistgov/v2-validation](https://github.com/usnistgov/v2-validation)
tag `v1.6.8`. That library used to be downloaded from
`https://hit-nexus.nist.gov/repository/releases`, which now redirects to an
HTML page and must not be used as a Maven repository.

`iis-core-model` depends on `mqe-validator` 2022.9-BETA, which is the
version produced by the `dependencies.json` pin.

To force rebuild and check out the git revisions in `dependencies.json`, use the `-f` flag:

```bash
./dependencies.sh build ../temp-dependencies -f
```

## Environment Variables

[example.env](example.env) Provides a working example and skeleton of Environment Variables to set up with H2 databases

Use
```cp example.env .env```
then configure the variables

## Compile and run

Compile and run with embedded H2 database:

```
mvn clean install ;
set -a;
source .env;
set +a;
java -jar iis-web/target/iis.jar;
```

## Compile and get WAR archive

Compile and obtain a war file:

```
mvn clean package -Pgenerate-war
```

### Build and run with Docker

Complete details for deployment are readable in docker-compose.yml
Run project with docker
```
mvn clean install; docker-compose up;
```
