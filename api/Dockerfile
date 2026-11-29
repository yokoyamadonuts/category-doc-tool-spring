# syntax=docker/dockerfile:1
FROM debian:bookworm AS verifier
RUN apt-get update && apt-get install -y --no-install-recommends \
      curl ca-certificates git clang make xz-utils libc6-dev \
    && rm -rf /var/lib/apt/lists/*
ENV PATH=/root/.elan/bin:$PATH
RUN curl -sSf https://raw.githubusercontent.com/leanprover/elan/master/elan-init.sh | sh -s -- -y --default-toolchain none
WORKDIR /src/catdoc-verified
# The toolchain layer only depends on lean-toolchain, so source edits do not reinstall Lean.
COPY catdoc-verified/lean-toolchain ./
RUN elan toolchain install "$(cat lean-toolchain)"
COPY catdoc-verified /src/catdoc-verified
# .git is not in the image, so the commit comes in as a build argument. build-exe.sh uses
# CATDOC_COMMIT as is (an ARG is visible to RUN) and never appends -dirty.
ARG CATDOC_COMMIT=unknown
RUN CATDOC_COMMIT=$CATDOC_COMMIT scripts/build-exe.sh

FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts ./
COPY gradle gradle
COPY domain domain
COPY api api
RUN --mount=type=cache,target=/root/.gradle ./gradlew :api:bootJar --no-daemon -x test

FROM eclipse-temurin:25-jre
WORKDIR /app
# wget is for the compose healthcheck; the Ubuntu base has neither wget nor curl.
RUN apt-get update && apt-get install -y --no-install-recommends wget \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app app
COPY --from=verifier /src/catdoc-verified/build/bin/catdoc-verify /app/bin/catdoc-verify
COPY --from=build /src/api/build/libs/api-*.jar app.jar
USER app
EXPOSE 18081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
