package com.jobhuntagent.app;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** The database of the tests: the local one where it is set up, otherwise a container. */
@TestConfiguration(proxyBeanMethods = false)
@Import(LocalTestDatabase.class)
public class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	@Conditional(LocalTestDatabase.Missing.class)
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:15"));
	}

}
