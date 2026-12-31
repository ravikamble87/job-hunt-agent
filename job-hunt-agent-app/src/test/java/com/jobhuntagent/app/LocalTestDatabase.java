package com.jobhuntagent.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Runs the tests on the PostgreSQL of this machine, in the test database named in
 * private/config/secrets.yaml. Each application context gets a schema of its own, because a
 * context expects an empty database and several of them are open at the same time.
 */
@TestConfiguration(proxyBeanMethods = false)
@Conditional(LocalTestDatabase.Available.class)
class LocalTestDatabase {

	/** Relative to the module folder, like the other paths of the tests. */
	private static final Path SETTINGS = Path.of("../private/config/secrets.yaml");

	private static final String PREFIX = "test_";

	@Bean(destroyMethod = "drop")
	Schema testSchema() throws SQLException {
		return Schema.create(read());
	}

	private static Properties read() {
		YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new FileSystemResource(SETTINGS));
		return yaml.getObject();
	}

	/** Never on a build server, and not in a fresh clone: these use a container. */
	static class Available implements Condition {

		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			return !"true".equals(System.getenv("CI")) && Files.exists(SETTINGS)
					&& read().containsKey("jobhunt.database.testUrl");
		}

	}

	static class Missing extends Available {

		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			return !super.matches(context, metadata);
		}

	}

	/** Takes the place of the spring.datasource properties. */
	record Schema(String databaseUrl, String name, String getUsername,
			String getPassword) implements JdbcConnectionDetails {

		static Schema create(Properties settings) throws SQLException {
			String url = settings.getProperty("jobhunt.database.testUrl");
			// The app checks this too, but not here: the tests start with the example settings.
			if (!url.matches("[^?]+_test")) {
				throw new IllegalStateException("jobhunt.database.testUrl must name a database that ends in _test");
			}
			// The time in the name tells later runs whether the schema was left behind.
			String name = PREFIX + Instant.now().getEpochSecond() + "_" + UUID.randomUUID().toString().substring(0, 8);
			Schema schema = new Schema(url, name, settings.getProperty("jobhunt.database.username", "jobhunt"),
					settings.getProperty("jobhunt.database.password"));
			try (Connection connection = schema.connect(); Statement statement = connection.createStatement()) {
				for (String abandoned : abandonedSchemas(statement)) {
					statement.execute("DROP SCHEMA IF EXISTS " + abandoned + " CASCADE");
				}
				statement.execute("CREATE SCHEMA " + name);
			}
			return schema;
		}

		/** Left by test runs that were killed. A day is longer than any run that is still going. */
		private static List<String> abandonedSchemas(Statement statement) throws SQLException {
			long limit = Instant.now().minus(Duration.ofDays(1)).getEpochSecond();
			List<String> abandoned = new ArrayList<>();
			try (ResultSet names = statement
				.executeQuery("SELECT nspname FROM pg_namespace WHERE nspname ~ '^test_[0-9]+_[0-9a-f]{8}$'")) {
				while (names.next()) {
					if (Long.parseLong(names.getString(1).split("_")[1]) < limit) {
						abandoned.add(names.getString(1));
					}
				}
			}
			return abandoned;
		}

		void drop() throws SQLException {
			try (Connection connection = connect(); Statement statement = connection.createStatement()) {
				statement.execute("DROP SCHEMA " + name + " CASCADE");
			}
		}

		private Connection connect() throws SQLException {
			return DriverManager.getConnection(databaseUrl, getUsername, getPassword);
		}

		/** Unqualified table names, as used everywhere, then mean this schema. */
		@Override
		public String getJdbcUrl() {
			return databaseUrl + "?currentSchema=" + name;
		}

		/** Keeps the password out of test reports. */
		@Override
		public String toString() {
			return "Schema[" + name + "]";
		}

	}

}
