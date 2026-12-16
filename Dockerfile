# ---- 빌드 ----
FROM eclipse-temurin:17-jdk AS builder

WORKDIR /build

# 실행 시 필수 파일 복사
COPY gradlew build.gradle.kts settings.gradle.kts ./
COPY gradle ./gradle

# 외부 라이브러리 복사
COPY libs ./libs

# 의존성을 먼저 받아 두어, 소스만 바뀌었을 때 다시 받지 않게 한다
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon dependencies > /dev/null

# 프로젝트 소스 폴더 복사 후 빌드
COPY src ./src
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar

# ---- 실행 ----
FROM eclipse-temurin:17-jre

ENV TZ=Asia/Seoul
WORKDIR /app

COPY --from=builder /build/build/libs/*-SNAPSHOT.jar ./app.jar

EXPOSE 8002

ENTRYPOINT ["java", "-jar", "app.jar"]
