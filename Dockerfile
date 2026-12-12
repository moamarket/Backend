# 빌드 단계: JDK로 jar를 만든다. 테스트는 CI에서 돌리므로 여기서는 건너뛴다
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# 의존성을 먼저 받아 두면 소스만 바뀔 때 이 층을 캐시에서 다시 쓴다
RUN ./gradlew dependencies --no-daemon > /dev/null
COPY src src
RUN ./gradlew bootJar --no-daemon

# 실행 단계: JRE만 담아 이미지를 작게 한다
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 moa && mkdir -p /app/uploads && chown moa /app/uploads
COPY --from=build /workspace/build/libs/*-SNAPSHOT.jar app.jar
USER moa
EXPOSE 8080
# 힙 상한은 compose의 JAVA_TOOL_OPTIONS로 준다 (서버 메모리에 맞춰, ADR-011)
ENTRYPOINT ["java", "-jar", "app.jar"]
