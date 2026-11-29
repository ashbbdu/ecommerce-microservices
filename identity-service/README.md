# identity-service

Minimal Spring Boot identity-service skeleton for the Commerce platform.

## Configuration

- Maven, Java 21, Spring Boot 4.1.1, Jar packaging
- Group: `com.commerce`
- Artifact: `identity-service`
- Java package: `com.commerce.identity`
- HTTP port: `8081`
- MySQL database: `identity`
- Flyway migration directory: `src/main/resources/db/migration`

## Run locally

Install Maven 3.9.11 and Java 21, then configure MySQL credentials with environment variables:

- `IDENTITY_DB_URL` (default: `jdbc:mysql://localhost:3306/identity?createDatabaseIfNotExist=true`)
- `IDENTITY_DB_USERNAME` (default: `root`)
- `IDENTITY_DB_PASSWORD` (default: empty)

Run `mvn spring-boot:run` from this directory. The project uses `spring.jpa.hibernate.ddl-auto=validate`; add Flyway SQL migrations before adding entities that require tables.

## Maven Wrapper note

`.mvn/wrapper/maven-wrapper.properties` is pinned to Maven 3.9.11 as requested. Official `mvnw` and `mvnw.cmd` scripts were not included because they could not be retrieved and verified in the generation environment. No substitute scripts were written.
