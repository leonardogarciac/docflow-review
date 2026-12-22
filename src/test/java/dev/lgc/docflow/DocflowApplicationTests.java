package dev.lgc.docflow;

import dev.lgc.docflow.support.PostgresConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresConfiguration.class)
class DocflowApplicationTests {

	@Test
	void contextLoads() {
	}

}
