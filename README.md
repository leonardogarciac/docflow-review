# DocFlow Review

Aplicación Spring Boot (Java 25, Maven) para la revisión de documentos. Por ahora es solo el esqueleto inicial: expone `GET /health` y no incluye base de datos, seguridad ni lógica de negocio.

## Requisitos

- Java 25 (JDK)
- No hace falta instalar Maven: se usa el wrapper `./mvnw`

## Compilar

```bash
./mvnw clean package
```

## Ejecutar los tests

```bash
./mvnw test
```

## Arrancar la aplicación

```bash
./mvnw spring-boot:run
```

Comprobación (puerto 8080 por defecto):

```bash
curl http://localhost:8080/health
# {"status":"UP"}
```
