# syntax=docker/dockerfile:1
# Build: docker build -t tmc-backend code/backend
# Chạy:  docker run -e SPRING_PROFILES_ACTIVE=core,edge -e SPRING_DATASOURCE_URL=... -p 8080:8080 tmc-backend

# ---------- build ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Tải dependency trước để Docker cache lại khi chỉ sửa code.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/backend-*.jar extract --layers --launcher --destination target/extracted

# ---------- run ----------
FROM eclipse-temurin:21-jre
RUN groupadd --system tmc && useradd --system --gid tmc --no-create-home tmc
WORKDIR /app

# Layered jar: lớp ít đổi (dependencies) trước, code ứng dụng sau cùng.
COPY --from=build /workspace/target/extracted/dependencies/ ./
COPY --from=build /workspace/target/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/target/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/target/extracted/application/ ./

USER tmc
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
