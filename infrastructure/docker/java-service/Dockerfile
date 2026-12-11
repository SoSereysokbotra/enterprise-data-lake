# syntax=docker/dockerfile:1
#
# One image template for every Spring Boot service (spec §15.4.4). Build context: services/.
#   docker build -f infrastructure/docker/java-service/Dockerfile \
#       --build-arg SERVICE=customer-service -t edl/customer-service:dev services
# Compose does this for the `apps` profile (infrastructure/compose/apps.yml).
#
# Base images are pinned by tag AND digest; record changes in infrastructure/VERSIONS.md.

ARG JDK_IMAGE=eclipse-temurin:21-jdk-noble@sha256:43151467884a80872f6b3683c08969a8d07188ce3d0c357da52bb7e931c350c1
ARG JRE_IMAGE=eclipse-temurin:21-jre-noble@sha256:d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443

# ---- Build: the service and the modules it depends on (common) ----
FROM ${JDK_IMAGE} AS build
ARG SERVICE
# unzip: without it mvnw fetches the .tar.gz distribution, which fails the SHA-256 pinned
# for the .zip in .mvn/wrapper/maven-wrapper.properties.
RUN --mount=type=cache,target=/var/cache/apt,sharing=locked \
    --mount=type=cache,target=/var/lib/apt/lists,sharing=locked \
    rm -f /etc/apt/apt.conf.d/docker-clean \
 && apt-get update -q && apt-get install -y -q --no-install-recommends unzip
WORKDIR /src
COPY . .
# Tests run in CI, not in the image build. The Maven repository is a BuildKit cache, so
# rebuilds do not download every dependency again. `sh mvnw`: the exec bit may be lost
# on a Windows checkout.
RUN --mount=type=cache,target=/root/.m2 \
    test -n "${SERVICE}" || { echo "build-arg SERVICE is required" >&2; exit 1; }; \
    sh mvnw -B -ntp -q -pl "${SERVICE}" -am package -DskipTests -Djacoco.skip=true \
 && cp "${SERVICE}/target/${SERVICE}-"*.jar /tmp/app.jar

# Split the jar into layers (dependencies change rarely, application code often), so a
# code change only rebuilds the small top layer.
WORKDIR /tmp/extract
RUN java -Djarmode=tools -jar /tmp/app.jar extract --layers --launcher --destination .

# ---- Runtime: JRE only, non-root ----
FROM ${JRE_IMAGE}
ARG SERVICE
RUN useradd --system --uid 10001 --no-create-home --shell /usr/sbin/nologin nexus
WORKDIR /app
COPY --from=build /tmp/extract/dependencies/ ./
COPY --from=build /tmp/extract/spring-boot-loader/ ./
COPY --from=build /tmp/extract/snapshot-dependencies/ ./
COPY --from=build /tmp/extract/application/ ./
USER 10001

# Memory (§15.4.4): heap at 65% of the container limit, SerialGC for the lowest overhead on
# small heaps. Target <= 350 MB RSS under a 384 MB limit.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError" \
    SERVICE_NAME=${SERVICE}

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
