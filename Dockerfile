FROM --platform=$BUILDPLATFORM  buildpack-deps:bullseye-scm AS source

WORKDIR /usr/src

RUN git clone --depth 1 https://github.com/MemShellParty/MemShellParty.git . && \
    rm -rf vul integration-test tools

# https://hub.docker.com/r/oven/bun
FROM --platform=$BUILDPLATFORM oven/bun:1.4.4 AS frontend

ARG ROUTE_ROOT_PATH=""
ARG CONTEXT_PATH=""

WORKDIR /usr/src/web

ENV VITE_APP_API_URL=${CONTEXT_PATH} \
    VITE_APP_BASE_PATH=${ROUTE_ROOT_PATH}/ui

COPY --from=source /usr/src/web/package.json /usr/src/web/bun.lock /usr/src/web/

RUN bun install --frozen-lockfile

COPY --from=source /usr/src/web /usr/src/web

RUN bun run build

# Gradle 发行版随官方镜像提供：services.gradle.org 会 307 到 GitHub Releases，
# 构建时在线下载偶发 504/超时。版本需与 gradle/wrapper/gradle-wrapper.properties 一致。
FROM --platform=$BUILDPLATFORM gradle:8.14.6-jdk21 AS gradle-dist

# https://hub.docker.com/_/eclipse-temurin/tags?name=21.
FROM --platform=$BUILDPLATFORM  eclipse-temurin:21.0.13_9-jdk-noble AS backend

WORKDIR /usr/src

COPY --from=source /usr/src /usr/src

COPY --from=gradle-dist /opt/gradle /opt/gradle

COPY --from=frontend /usr/src/memshell-party-boot/src/main/resources /usr/src/memshell-party-boot/src/main/resources

RUN /opt/gradle/bin/gradle :memshell-party-boot:bootjar -x test

# 官方插件随镜像分发：拉取各仓库最新 release 的插件 jar，并按发布附件校验。
# 插件是与架构无关的纯 Java 包，只需在 BUILDPLATFORM 上执行一次。
FROM --platform=$BUILDPLATFORM alpine:3.22 AS plugins

RUN apk add --no-cache curl jq && \
    mkdir -p /plugins && \
    for repo in playframework dubbo blade; do \
        release=$(curl -fsSL --retry 3 --connect-timeout 10 --max-time 60 "https://api.github.com/repos/MemShellParty/memshell-party-${repo}/releases/latest") && \
        url=$(printf '%s' "$release" | jq -er '.name as $version | [.assets[] | select(.name | endswith("-plugin-" + ($version | ltrimstr("v")) + ".jar"))] | first | .browser_download_url') && \
        file=$(basename "$url") && \
        curl -fsSL --retry 3 --connect-timeout 10 --max-time 120 "$url" -o "/plugins/$file" && \
        checksum=$(curl -fsSL --retry 3 --connect-timeout 10 --max-time 60 "$(dirname "$url")/SHA256SUMS" | awk -v file="$file" '{ name=$2; sub(/^\.\//, "", name); if (name == file) print $1 }') && \
        test -n "$checksum" && \
        printf '%s  %s\n' "$checksum" "$file" | (cd /plugins && sha256sum -c -); \
    done

FROM eclipse-temurin:21.0.13_9-jre-noble

LABEL authors="ReaJason<reajason1225@gmail.com>"

WORKDIR /app

RUN groupadd -r spring && \
    useradd -r -g spring spring

COPY --from=backend --chown=spring:spring /usr/src/memshell-party-boot/build/libs/*.jar app.jar

COPY --from=plugins --chown=spring:spring /plugins/ /app/plugins/

USER spring:spring

ENV INTERNAL_JAVA_OPTS="\
    -Djava.security.egd=file:/dev/./urandom -Dfastison.parser.safeMode=true \
    --add-opens=java.base/java.util=ALL-UNNAMED \
    --add-opens=java.xml/com.sun.org.apache.xalan.internal.xsltc.trax=ALL-UNNAMED \
    --add-opens=java.xml/com.sun.org.apache.xalan.internal.xsltc.runtime=ALL-UNNAMED"

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS $INTERNAL_JAVA_OPTS -jar app.jar $BOOT_OPTS"]
