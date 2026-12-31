package com.jobhuntagent.app.sweep;

import java.time.LocalDate;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Counts actions per Indian calendar day. The database does the counting, so parallel agents cannot exceed a cap. */
@Repository
public class DailyCaps {

	private final JdbcClient jdbcClient;

	DailyCaps(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/**
	 * Uses one of today's places, or returns false if none is left. The check and the increase
	 * are one statement, and the row stays locked until the caller's transaction ends.
	 */
	public boolean tryUse(LocalDate day, String name, int cap) {
		if (cap <= 0) {
			return false;
		}
		return jdbcClient.sql("""
				INSERT INTO daily_counter AS c (day, name, used) VALUES (:day, :name, 1)
				ON CONFLICT (day, name) DO UPDATE SET used = c.used + 1 WHERE c.used < :cap
				""").param("day", day).param("name", name).param("cap", cap).update() == 1;
	}

	public void giveBack(LocalDate day, String name) {
		jdbcClient.sql("UPDATE daily_counter SET used = used - 1 WHERE day = :day AND name = :name")
			.param("day", day)
			.param("name", name)
			.update();
	}

	public int used(LocalDate day, String name) {
		return jdbcClient.sql("SELECT used FROM daily_counter WHERE day = :day AND name = :name")
			.param("day", day)
			.param("name", name)
			.query(Integer.class)
			.optional()
			.orElse(0);
	}

}
