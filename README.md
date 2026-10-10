# RutaLimpia - Microservicios

4 microservicios Spring Boot (Java 21, Maven, JPA + MySQL):

| Servicio        | Puerto | Base de datos     |
|-----------------|--------|-------------------|
| autenticacion   | 8081   | db_autenticacion  |
| solicitudes     | 8082   | db_solicitudes    |
| flota           | 8083   | db_flota          |
| rutas           | 8084   | db_rutas          |

## Requisitos
- MySQL corriendo en localhost:3306 (usuario root / password root, ajustar en application.properties)
- JDK 21+

## Ejecutar cada servicio
```
cd autenticacion
mvn spring-boot:run
```
(igual en solicitudes, flota y rutas)

## Endpoints principales

### autenticacion (8081)
- POST /auth/registro  {nombre, email, password, rol: "VECINO" | "CONDUCTOR"}
- POST /auth/login     {email, password} -> {token, rol, nombre, id}

### solicitudes (8082)
- POST /solicitudes   {vecinoId, direccion, tipoResiduo, horarioPreferido} -> 202 + folio
- GET  /solicitudes?vecinoId=1
- GET  /solicitudes/{id}

### flota (8083)
- POST /flota/camiones  {patente, capacidad, conductorId, disponible}
- GET  /flota/camiones
- GET  /flota/camiones/disponibles
- PUT  /flota/camiones/{id}/disponibilidad  {disponible: true|false}

### rutas (8084)
- POST /rutas/hojas  {conductorId, camionId, fecha}
- GET  /rutas/conductor/{conductorId}/hojas
- POST /rutas/paradas  {hojaRutaId, solicitudId, direccion, tipoResiduo}
- GET  /rutas/hojas/{hojaRutaId}/paradas
- PUT  /rutas/paradas/{id}/resultado  {estado: "REALIZADA" | "NO_REALIZADA"}

## Notas
- solicitudes publica un mensaje en SQS al crear la solicitud. Si `sqs.queue.url` está vacío en application.properties, solo lo registra en consola (modo local).
- El nombre de la carpeta original "Proyecto predeterminado" impidió crear directorios de build (OneDrive/permisos), por eso el proyecto se copió a C:\Users\Diazl\rutalimpia.
