# ========================================
# 1. Build Stage
# ========================================
FROM eclipse-temurin:25-jdk AS builder

WORKDIR /app

# Gradle 빌드에 필요한 파일 복사
COPY gradle/ gradle/
COPY gradlew .
COPY build.gradle.kts .
COPY settings.gradle.kts .
# 애플리케이션 소스 복사
COPY src/ src/

# Spring Boot 실행 JAR 생성
RUN chmod +x gradlew
RUN ./gradlew bootJar --no-daemon
# 실행 가능한 JAR 파일 추출
RUN set -eu; \
    set -- $(find build/libs -maxdepth 1 -type f \
      -name '*.jar' ! -name '*-plain.jar'); \
    [ "$#" -eq 1 ]; \
    cp "$1" /app.jar

# ========================================
# 2. Runtime Stage
# ========================================
FROM eclipse-temurin:25-jre

WORKDIR /app

COPY --from=builder --chown=10001:10001 \
    /app.jar /app/app.jar

USER 10001:10001

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]