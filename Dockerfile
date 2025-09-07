FROM maven:3.8.3-openjdk-17 AS builder
WORKDIR /build
COPY pom.xml .
COPY src ./src

RUN mvn -B dependency:copy-dependencies package -DskipTests -DoutputDirectory=target/dependency

# Stage runtime
FROM openjdk:17-jdk-slim
WORKDIR /app/bin

EXPOSE 8080

COPY --from=builder /build/target/classes /app/bin/classes
COPY --from=builder /build/target/dependency /app/bin/dependency

CMD ["java", "-cp", "classes:dependency/*", "escuelaing.edu.co.Main"]