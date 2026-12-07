# 插件随镜像分发：拉取 playframework 仓库最新 release 的插件 jar。
# 插件是与架构无关的纯 Java 包，只需在 BUILDPLATFORM 上执行一次。
FROM --platform=$BUILDPLATFORM alpine:3.22 AS plugins

RUN apk add --no-cache curl jq && \
    release=$(curl -fsSL --retry 3 "https://api.github.com/repos/MemShellParty/memshell-party-playframework/releases/latest") && \
    url=$(printf '%s' "$release" | jq -er '[.assets[] | select(.name | endswith(".jar"))] | first | .browser_download_url') && \
    mkdir -p /plugins && \
    curl -fsSL --retry 3 "$url" -o "/plugins/$(basename "$url")"

FROM eclipse-temurin:21.0.13_9-jre-noble

LABEL authors="ReaJason<reajason1225@gmail.com>"

WORKDIR /app

RUN groupadd -r spring && \
    useradd -r -g spring spring

COPY --chown=spring:spring build/libs/*.jar app.jar

COPY --from=plugins --chown=spring:spring /plugins/ /app/plugins/

USER spring:spring

ENV INTERNAL_JAVA_OPTS="\
    -Djava.security.egd=file:/dev/./urandom -Dfastison.parser.safeMode=true \
    --add-opens=java.base/java.util=ALL-UNNAMED \
    --add-opens=java.xml/com.sun.org.apache.xalan.internal.xsltc.trax=ALL-UNNAMED \
    --add-opens=java.xml/com.sun.org.apache.xalan.internal.xsltc.runtime=ALL-UNNAMED"

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS $INTERNAL_JAVA_OPTS -jar app.jar $BOOT_OPTS"]