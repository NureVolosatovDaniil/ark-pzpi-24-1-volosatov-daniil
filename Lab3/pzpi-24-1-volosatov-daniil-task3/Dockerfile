FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
COPY database/ database/
RUN sh ./mvnw -B -ntp clean verify

FROM eclipse-temurin:21-jre-jammy AS runtime
USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl gnupg \
    && install -d /usr/share/postgresql-common/pgdg \
    && curl --fail --silent --show-error https://www.postgresql.org/media/keys/ACCC4CF8.asc \
       -o /usr/share/postgresql-common/pgdg/apt.postgresql.org.asc \
    && echo 'deb [signed-by=/usr/share/postgresql-common/pgdg/apt.postgresql.org.asc] https://apt.postgresql.org/pub/repos/apt jammy-pgdg main' \
       > /etc/apt/sources.list.d/pgdg.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends postgresql-client-18 \
    && update-ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system leaktrack \
    && useradd --system --gid leaktrack --home-dir /app --shell /usr/sbin/nologin leaktrack \
    && install -d -o leaktrack -g leaktrack -m 0700 /app/var/backups /app/tmp
WORKDIR /app
COPY --from=build --chown=root:root /workspace/target/leaktrack-0.0.1-SNAPSHOT.jar /app/app.jar
ENV SPRING_PROFILES_ACTIVE=render \
    TMPDIR=/app/tmp \
    JAVA_TOOL_OPTIONS="-Xms64m -Xmx256m -Xss512k -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/app/tmp" \
    LEAKTRACK_BACKUP_DIRECTORY=/app/var/backups
USER leaktrack
STOPSIGNAL SIGTERM
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
