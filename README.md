# RutaLimpia - Servicio de Solicitudes de Retiro

[![CI/CD](https://github.com/RutaLimpia/ms-solicitudes/actions/workflows/ci-cd.yml/badge.svg)](https://github.com/RutaLimpia/ms-solicitudes/actions/workflows/ci-cd.yml)

Recibe las solicitudes de los vecinos, responde con folio de inmediato y publica la solicitud en SQS para asignación asíncrona. Puerto 8082. Base de datos: `db_solicitudes` (MySQL).

## Endpoints públicos (vía API Gateway)

Todos requieren JWT. API Gateway envía la identidad en los headers `X-Usuario-Id`.

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/v1/solicitudes` | Body: `{direccion, tipoResiduo, horarioPreferido}`. Responde **202** con `folio`. El vecino se toma del header `X-Usuario-Id`, nunca del body: no se acepta un `vecinoId` enviado por el cliente. |
| GET | `/v1/solicitudes` | Solo las solicitudes del usuario autenticado. |
| GET | `/v1/solicitudes/{id}` | Solo si pertenece al usuario. Si es ajena o no existe, responde 404. |
| DELETE | `/v1/solicitudes/{id}` | Cancela la solicitud (borrado lógico: la fila se conserva con estado `CANCELADA`). Responde **204** sin cuerpo; repetirlo también responde 204. Si está `ASIGNADA`, `REALIZADA` o `NO_REALIZADA`, responde **409** con `{"error": "..."}`. Si es ajena o no existe, 404. |

## Endpoints internos (red privada, sin ruta de gateway)

| Método | Ruta | Descripción |
|---|---|---|
| PUT | `/v1/solicitudes/{id}/estado` | Body: `{estado}`. Estados válidos: `PENDIENTE`, `ASIGNADA`, `REALIZADA`, `NO_REALIZADA`, `CANCELADA`. Lo usan la Lambda de asignación y `ms-rutas`. Si la solicitud ya está `CANCELADA`, responde **409** y no la modifica. |
| GET | `/v1/solicitudes/{id}/estado` | Responde `{"estado": "..."}`, o 404 si no existe. La Lambda de asignación lo consulta antes de asignar. |

## Cancelación y asignación simultáneas

El mensaje de SQS no se retira al cancelar: la Lambda consulta el estado antes de asignar y omite las solicitudes que no están `PENDIENTE`. Si ambas operaciones coinciden, la cancelación y el cambio de estado leen la fila con bloqueo (`SELECT ... FOR UPDATE`) dentro de una transacción, y se ejecutan una después de la otra: si gana la cancelación, la Lambda recibe 409; si gana la asignación, el vecino recibe 409.

## Mensaje SQS

Al crear una solicitud se publica en la cola:

```json
{"solicitudId": 7, "folio": "RL-1A2B3C4D", "direccion": "Calle 1", "tipoResiduo": "VIDRIO"}
```

Sin la variable `SQS_QUEUE_URL` (propiedad `sqs.queue.url`), el mensaje solo se registra en consola con el prefijo `[SQS-SIMULADO]` (modo local).

## Ejecutar

```
mvn spring-boot:run   # desde la carpeta ms-solicitudes
```

## Pruebas

```
mvn test
```

## Docker

Requiere Docker en ejecución, con BuildKit (activo por defecto desde Docker 23). Los comandos usan la red `rutalimpia-net` y el contenedor `mysql-rl`, compartidos con los demás microservicios.

Preparar la red y MySQL (una sola vez; omitir si ya existen):

```
docker network create rutalimpia-net
docker run -d --name mysql-rl --network rutalimpia-net -e MYSQL_ROOT_PASSWORD=root -p 3308:3306 mysql:8.4
```

Construir y ejecutar (esperar antes a que MySQL acepte conexiones):

```
docker build -t rutalimpia/solicitudes:1.0 .
docker run -d --name solicitudes --network rutalimpia-net -p 8082:8082 -e DB_URL="jdbc:mysql://mysql-rl:3306/db_solicitudes?createDatabaseIfNotExist=true" -e DB_USER=root -e DB_PASSWORD=root rutalimpia/solicitudes:1.0
```

Comprobar el estado:

```
curl http://localhost:8082/actuator/health
docker ps   # la columna STATUS debe mostrar (healthy)
```

La clave `root` es solo para pruebas locales.

### Variables de entorno

| Variable | Valor por defecto | Uso |
|---|---|---|
| `PORT` | `8082` | Puerto HTTP. El `HEALTHCHECK` usa el mismo valor. Si se cambia, ajustar también `-p` (por ejemplo `-e PORT=9090 -p 9090:9090`). |
| `DB_URL` | `jdbc:mysql://localhost:3307/db_solicitudes?createDatabaseIfNotExist=true` | URL JDBC. En contenedor se debe definir, porque `localhost` es el propio contenedor. |
| `DB_USER` | `root` | Usuario de la base de datos. |
| `DB_PASSWORD` | secret `db_password`; si no existe, vacío | Clave de la base de datos. |
| `SHOW_SQL` | `false` | Muestra en el log las sentencias SQL. |
| `SQS_QUEUE_URL` | vacío | URL de la cola SQS. Vacío: el mensaje solo se registra en el log (`[SQS-SIMULADO]`). |

La imagen define además `JAVA_TOOL_OPTIONS` (por defecto `-XX:MaxRAMPercentage=75`), que la JVM lee automáticamente. Al redefinirla con `-e` se reemplaza el valor completo.

### Publicar en una cola SQS real

Hay que pasar `SQS_QUEUE_URL` y las credenciales del lab de AWS Academy: `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` y `AWS_SESSION_TOKEN`. La cola debe estar en la región `us-east-1`.

Definir primero las tres credenciales como variables de entorno en la terminal. Con `-e NOMBRE`, sin valor, Docker las toma de la terminal y no quedan escritas en el comando. Si el contenedor `solicitudes` ya existe, eliminarlo antes con `docker rm -f solicitudes`.

```
docker run -d --name solicitudes --network rutalimpia-net -p 8082:8082 -e DB_URL="jdbc:mysql://mysql-rl:3306/db_solicitudes?createDatabaseIfNotExist=true" -e DB_USER=root -e DB_PASSWORD=root -e SQS_QUEUE_URL="https://sqs.us-east-1.amazonaws.com/<cuenta>/<cola>" -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY -e AWS_SESSION_TOKEN rutalimpia/solicitudes:1.0
```

Las credenciales del lab son temporales: al renovarlas hay que recrear el contenedor. Si la publicación falla, el servicio responde **503** y no conserva la solicitud. No se deben guardar las credenciales en la imagen ni en el repositorio.

### Docker secrets (Swarm)

La aplicación carga como propiedades los archivos de `/run/secrets/` (`spring.config.import=optional:configtree:/run/secrets/`). La clave se resuelve en este orden:

1. Variable de entorno `DB_PASSWORD`.
2. Archivo `/run/secrets/db_password`.
3. Vacío.

En Swarm, crear el secret, asociarlo al servicio (`--secret db_password`) y **no** definir `DB_PASSWORD`, porque tiene prioridad:

```
printf '%s' '<clave>' | docker secret create db_password -
```

### Buenas prácticas del Dockerfile

- **Multi-stage:** Maven y el JDK quedan en la etapa de build; la imagen final solo lleva el JRE y la aplicación.
- **Caché de dependencias:** `pom.xml` se copia y resuelve (`dependency:go-offline`) antes que `src`, así un cambio de código reutiliza esa capa. Además, `RUN --mount=type=cache` conserva el repositorio de Maven entre builds sin incluirlo en la imagen.
- **Imágenes reproducibles:** las dos imágenes base están fijadas por digest.
- **Capas de Spring Boot:** el jar se extrae en `dependencies`, `spring-boot-loader`, `snapshot-dependencies` y `application`. Al cambiar el código solo se vuelve a publicar la última, que es pequeña.
- **JRE Alpine:** `eclipse-temurin:21-jre-alpine` reduce el tamaño y la superficie de ataque.
- **Usuario no root:** el proceso corre como `spring`, sin permiso de escritura sobre `/app`.
- **Healthcheck:** consulta `/actuator/health` en el puerto `PORT`; Actuator expone solo `health` e `info`.
- **Apagado ordenado:** el `ENTRYPOINT` está en forma exec, sin shell, por lo que `java` es el PID 1 y recibe `SIGTERM`.
- **Memoria:** `MaxRAMPercentage=75` limita el heap según la memoria del contenedor.
- **Contexto reducido:** `.dockerignore` deja fuera `target/`, `.git/` y archivos del IDE.
- **Metadatos:** etiquetas OCI `title`, `description` y `source`.

Los tests no se ejecutan al construir la imagen (`-DskipTests`); corresponden al pipeline.

### Actualizar las imágenes base

Al estar fijadas por digest, no reciben parches solas. Para actualizarlas, descargar el tag, obtener el digest y reemplazarlo en el `FROM` correspondiente:

```
docker pull eclipse-temurin:21-jre-alpine
docker inspect --format "{{index .RepoDigests 0}}" eclipse-temurin:21-jre-alpine
```

Para la etapa de build, repetir con `maven:3.9-eclipse-temurin-21`.

Los paquetes de Alpine de la imagen final se actualizan al construir (`RUN apk upgrade --no-cache`): el digest fija la imagen base, no sus paquetes. Se agregó porque el escaneo de ECR marcó `zlib` (CRITICAL) y `openssl` (HIGH) en la imagen base fijada, cuando Alpine ya publicaba las versiones corregidas (`zlib 1.4-r0` y `openssl 3.5.10-r0`, que son las que trae la imagen). A cambio, dos construcciones del mismo código pueden diferir si Alpine publica paquetes nuevos entre una y otra.

## CI/CD

Pipeline: [`.github/workflows/ci-cd.yml`](.github/workflows/ci-cd.yml). Se ejecuta con cada push a `main` (salvo que solo cambien archivos `.md`) o a mano desde la pestaña Actions. Despliega **solo este servicio**, sin tocar a los demás.

```
 push a main
     │
     ▼
 ┌────────────────┐    ┌──────────────────────┐    ┌────────────────────────────────┐
 │ test           │───►│ build-push           │───►│ deploy                         │
 │ mvn verify     │    │ imagen → ECR         │    │ swarm-actualizar-servicio.sh   │
 │ reportes       │    │ tag = SHA del commit │    │ lock · espera · health         │
 │ surefire       │    │ escaneo de ECR       │    │ rollback automático            │
 └────────────────┘    └──────────────────────┘    │ tag desplegado → SSM           │
                                                   └────────────────────────────────┘
```

| Etapa | Qué hace |
|---|---|
| `test` | `mvn -B verify` con Java 21. Publica los reportes de surefire como artefacto y un resumen de pruebas (ejecutadas, fallidas y omitidas). |
| `build-push` | Construye la imagen (`linux/amd64`, caché de GitHub Actions) y la sube a ECR (`rutalimpia/solicitudes`) con el **SHA completo del commit** y `latest`, con la etiqueta `org.opencontainers.image.revision`. Espera el escaneo de ECR y resume los hallazgos por severidad. |
| `deploy` | Descarga los scripts de [`infraestructura`](https://github.com/RutaLimpia/infraestructura) y ejecuta `swarm-actualizar-servicio.sh solicitudes <sha>`: lock para que dos despliegues no choquen, `docker service update` con `start-first`, espera, comprobación de `/actuator/health` y registro del tag en `/rutalimpia/tag/solicitudes`. Se ejecuta en el entorno `dev` de GitHub, que muestra la URL del API. |

- **Credenciales de AWS:** los secrets `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` y `AWS_SESSION_TOKEN` son de la organización y **cambian en cada sesión del Learner Lab**. Al iniciar el lab, desde `infraestructura`: `bash aws/actualizar-credenciales-github.sh`. Sin el lab encendido y los secrets al día, el pipeline falla.
- **Trazabilidad:** del commit a la imagen (tag = SHA), de la imagen al commit (etiqueta OCI) y de ambos a lo que corre en el Swarm (`aws ssm get-parameter --name /rutalimpia/tag/solicitudes`). Cada ejecución deja un resumen con el servicio, el tag, el commit, la imagen y las réplicas.
- **Escaneo de ECR:** los hallazgos CRITICAL se muestran como advertencia visible, pero **no bloquean** el pipeline (decisión documentada en el workflow y en el README de infraestructura).
- **Si la actualización falla:** Swarm revierte solo, el job termina en error y `/rutalimpia/tag/solicitudes` conserva la versión anterior. Para volver a una versión: `bash aws/swarm-actualizar-servicio.sh solicitudes <tag anterior>`.
