# DocFlow Review

Aplicación Spring Boot (Java 25, Maven) para la revisión de documentos. Por ahora es solo el esqueleto inicial: expone `GET /health` y no incluye base de datos, seguridad ni lógica de negocio.

## Requisitos

- JDK 25 (no basta el JRE: hace falta `javac`)
- No hace falta instalar Maven: se usa el wrapper `./mvnw`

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

```bash
./mvnw spring-boot:run
```

Comprobación (puerto 8080 por defecto):

```bash
curl http://localhost:8080/health
# {"status":"UP"}
```
