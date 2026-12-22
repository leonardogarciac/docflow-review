# DocFlow Review

Aplicación Spring Boot (Java 25, Maven) para la revisión de documentos. Expone `GET /health` y la subida de documentos (`POST /documents`) con extracción simulada y validaciones, sobre PostgreSQL. Los duplicados de negocio (mismo emisor y número de factura) se marcan en la subida. La cola, el detalle, las decisiones y el reintento de extracción aún no existen; tampoco hay autenticación.

## Requisitos

- JDK 25 (no basta el JRE: hace falta `javac`)
- No hace falta instalar Maven: se usa el wrapper `./mvnw`
- Docker: lo usan los tests de integración (Testcontainers)
- Un PostgreSQL para arrancar la aplicación

### Fijar Java 25 solo para este proyecto (Linux)

El proyecto exige Java 25 y no requiere cambiar el Java por defecto del sistema. Fija `JAVA_HOME` en la terminal donde vayas a trabajar:

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
```

O solo para un comando:

```bash
JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 ./mvnw test
```

Comprueba que Maven usa Java 25 con `./mvnw -v`; la línea `Java version` debe empezar por `25`:

```
Java version: 25.0.5.1, vendor: Ubuntu, runtime: /usr/lib/jvm/java-25-openjdk-amd64
```

Si compilas con otra versión, el plugin Maven Enforcer detiene la build en la fase `validate` con un error como este:

```
[ERROR] Rule 0: org.apache.maven.enforcer.rules.version.RequireJavaVersion failed with message:
DocFlow Review requiere Java 25. Fija JAVA_HOME a un JDK 25 (...) y vuelve a ejecutar ./mvnw.
```

## Compilar

```bash
./mvnw clean package
```

## Ejecutar los tests

```bash
./mvnw test
```

## Arrancar la aplicación

La aplicación necesita un PostgreSQL; las tablas las crea Flyway al arrancar. Por ejemplo, para desarrollo local:

```bash
docker run -d --name docflow-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=docflow -e POSTGRES_USER=docflow -e POSTGRES_PASSWORD=docflow postgres:17

export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/docflow
export SPRING_DATASOURCE_USERNAME=docflow
export SPRING_DATASOURCE_PASSWORD=docflow
./mvnw spring-boot:run
```

Solo se admite una instancia contra la misma base de datos.

Comprobación (puerto 8080 por defecto):

```bash
curl http://localhost:8080/health
# {"status":"UP"}

curl -F file=@src/test/resources/scenarios/total-mismatch.pdf http://localhost:8080/documents
```
