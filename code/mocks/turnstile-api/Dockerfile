# syntax=docker/dockerfile:1
# Build: docker build -t tmc-turnstile-mock code/mocks/turnstile-api
# Chạy:  docker run -p 8081:8081 tmc-turnstile-mock   (trang cổng: http://localhost:8081/?panel=1)

# ---------- build ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Tải dependency trước để Docker cache lại khi chỉ sửa code.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/turnstile-mock-*.jar extract --layers --launcher --destination target/extracted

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
EXPOSE 8081
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
