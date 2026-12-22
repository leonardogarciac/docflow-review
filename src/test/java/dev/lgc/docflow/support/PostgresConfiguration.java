package dev.lgc.docflow.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresConfiguration {

	@Bean(destroyMethod = "")
	@ServiceConnection
	PostgreSQLContainer postgres() {
		return Postgres.CONTAINER;
	}

}
