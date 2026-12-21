# LeoNix Server (Spring Boot)

Spring Boot 3 backend application configured with Feature-Driven architecture.

## Requirements
- Java 17+
- Gradle 8+ or Maven 3.8+

## Running the application
Using Gradle:
```bash
./gradlew bootRun
```
Or Maven:
```bash
mvn spring-boot:run
```

The server starts on port `8080` by default.

### Local `.env`

The server includes `springboot3-dotenv`, so `./gradlew bootRun` loads `server/.env` automatically. The file is optional and ignored when missing. Operating-system environment variables take precedence over values in `.env`.

Use the `APP_*` names shown in `.env.example` (for example, `APP_JWT_SECRET` and `APP_CORS_ALLOWED_ORIGINS`). Existing `JWT_SECRET` and `JWT_EXPIRATION_MS` names are also accepted as local compatibility fallbacks.

Production does not depend on the image containing `.env`; Docker Compose injects production variables into the container.
