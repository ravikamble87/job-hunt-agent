package com.jobhuntagent.app.llm;

import java.time.Clock;
import java.time.ZoneOffset;

import com.jobhuntagent.app.settings.CostSettings;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Paid services are used only after the user allowed each of them in the dashboard. */
@Repository
public class PaidServices {

	private final JdbcClient jdbcClient;

	private final CostSettings settings;

	private final Clock clock;

	PaidServices(JdbcClient jdbcClient, CostSettings settings, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.settings = settings;
		this.clock = clock;
	}

	public boolean allowed(String service) {
		return !settings.paidServicesNeedApproval()
				|| jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM paid_approval WHERE service = :service)")
					.param("service", service)
					.query(Boolean.class)
					.single();
	}

	public void allow(String service) {
		jdbcClient.sql("INSERT INTO paid_approval (service, approved_at) VALUES (:service, :now) ON CONFLICT DO NOTHING")
			.param("service", service)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.update();
	}

	public void forbid(String service) {
		jdbcClient.sql("DELETE FROM paid_approval WHERE service = :service").param("service", service).update();
	}

}
