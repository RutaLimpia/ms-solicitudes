package com.rutalimpia.solicitudes;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// Verifica que el servicio arranca: cableado de beans, propiedades y JPA.
// Usa H2 en memoria en lugar de MySQL.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:solicitudes;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"
})
class ContextoTest {

    @Test
    void levantaElContexto() {
    }
}
