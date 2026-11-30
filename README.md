# RutaLimpia - Servicio de Solicitudes de Retiro

Recibe las solicitudes de los vecinos, responde con folio de inmediato y publica la solicitud en SQS para asignación asíncrona. Puerto 8082. Base de datos: `db_solicitudes` (MySQL).

## Endpoints públicos (vía API Gateway)

Todos requieren JWT. API Gateway envía la identidad en los headers `X-Usuario-Id`.

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/v1/solicitudes` | Body: `{direccion, tipoResiduo, horarioPreferido}`. Responde **202** con `folio`. El vecino sale del body: nunca se acepta un `vecinoId` enviado por el cliente. |
| GET | `/v1/solicitudes` | Solo las solicitudes del usuario autenticado. |
| GET | `/v1/solicitudes/{id}` | Solo si pertenece al usuario. Si es ajena o no existe, responde 404. |

## Endpoint interno (red privada, sin ruta de gateway)

| Método | Ruta | Descripción |
|---|---|---|
| PUT | `/v1/solicitudes/{id}/estado` | Body: `{estado}`. Estados válidos: `PENDIENTE`, `ASIGNADA`, `REALIZADA`, `NO_REALIZADA`. Lo usa la Lambda de asignación. |

## Mensaje SQS

Al crear una solicitud se publica en la cola:

```json
{"solicitudId": 7, "folio": "RL-1A2B3C4D", "direccion": "Calle 1", "tipoResiduo": "VIDRIO"}
```

Sin `sqs.queue.url` en `application.properties`, el mensaje solo se registra en consola (modo local).

## Ejecutar

```
mvn spring-boot:run   # desde la carpeta ms-solicitudes
```

## Pruebas

```
mvn test
```
