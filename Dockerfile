FROM gradle:8.14.6-jdk17 AS builder
WORKDIR /workspace
COPY . .
RUN ./gradlew bootJar --no-daemon

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN apk add --no-cache ffmpeg fontconfig ttf-dejavu
RUN addgroup -g 1000 -S spring && adduser -u 1000 -S spring -G spring
COPY --from=builder /workspace/build/libs/*.jar app.jar
RUN mkdir -p /app/uploads /app/logs && chown -R spring:spring /app
USER spring
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
