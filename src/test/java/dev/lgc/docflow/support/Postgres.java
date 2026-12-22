package dev.lgc.docflow.support;

import org.testcontainers.postgresql.PostgreSQLContainer;

/** Un único PostgreSQL por ejecución; lo comparten los contextos que se abren para simular reinicios. */
public final class Postgres {

	public static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer("postgres:17");

	static {
		CONTAINER.start();
	}

	private Postgres() {
	}

}
