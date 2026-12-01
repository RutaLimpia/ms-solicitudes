# syntax=docker/dockerfile:1

# ---------- Etapa 1: build ----------
# maven:3.9-eclipse-temurin-21
FROM maven@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build
WORKDIR /build

# Solo el pom primero: la capa queda en caché mientras no cambie.
# El cache mount conserva el repositorio de Maven entre builds sin guardarlo en la imagen.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B dependency:go-offline

# Los tests se ejecutan en el pipeline, no al construir la imagen
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B package -DskipTests

# Separa el jar en capas, de la que menos cambia a la que más
RUN cp target/*.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ---------- Etapa 2: runtime ----------
# eclipse-temurin:21-jre-alpine
FROM eclipse-temurin@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70

# La imagen base trae paquetes de Alpine desactualizados (zlib y openssl, hallazgos del escaneo
# de ECR). Se actualizan al construir: el digest fija la imagen base, no sus paquetes
RUN apk upgrade --no-cache

LABEL org.opencontainers.image.title="ms-solicitudes" \
      org.opencontainers.image.description="RutaLimpia: solicitudes de retiro de los vecinos" \
      org.opencontainers.image.source="https://github.com/RutaLimpia/ms-solicitudes"

# Usuario y grupo de sistema sin privilegios
RUN addgroup -S spring && adduser -S spring -G spring

WORKDIR /app

# Los archivos quedan como root: el usuario spring puede leerlos, pero no modificarlos
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./

USER spring

# La JVM lee JAVA_TOOL_OPTIONS sola: usa hasta el 75 % de la memoria del contenedor
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENV PORT=8082

EXPOSE 8082

# Forma shell: ${PORT} se resuelve dentro del contenedor
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -qO- "http://localhost:${PORT}/actuator/health" || exit 1

# Forma exec: java es el PID 1 y recibe SIGTERM
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
