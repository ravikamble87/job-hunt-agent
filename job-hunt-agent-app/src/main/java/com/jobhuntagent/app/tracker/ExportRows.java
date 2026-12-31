package com.jobhuntagent.app.tracker;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.config.BusinessTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What the app adds to each sheet of the tracker. The names of the columns are the beginnings of
 * the headings, in small letters and without signs; docs/tracker-mapping.md explains them.
 * Rows come in the order in which they were found, so that they stay where they are from one
 * day to the next. Archived things are included.
 */
@Repository
class ExportRows {

	private static final String TIER = """
			CASE c.bucket WHEN 'TARGET_IMMEDIATELY' THEN 'Target Immediately' WHEN 'MONITOR_CLOSELY' THEN 'Monitor Closely'
			    WHEN 'EARLY_SIGNAL' THEN 'Early Signal' END""";

	private static final String TITLES = """
			(SELECT string_agg(p.title, ' + ' ORDER BY p.id) FROM action_job aj JOIN job_posting p ON p.id = aj.job_id
			 WHERE aj.action_id = a.id)""";

	private static final String CHANNEL = """
			CASE a.type WHEN 'EMAIL' THEN 'Email' WHEN 'APPLY' THEN 'Portal' ELSE 'LI' END""";

	private final JdbcClient jdbcClient;

	ExportRows(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Companies of the tracker itself are left out: they are in the file already. */
	List<Map<String, Object>> companies() {
		return rows("""
				SELECT c.name AS "company name", c.segment AS "industry sector",
				    s.s AS "s strategic", s.m AS "m market", s.a AS "a aggressive", s.r AS "r revenue", s.t AS "t talent",
				    r.other_signals AS "other signals", c.signal_score AS "signal score", r.signal_recency AS "signal recency",
				    COALESCE(s.number, 0) AS "no of signals", %s AS "priority tier", r.likely_hiring_need AS "likely hiring need",
				    CASE WHEN c.hidden_gem THEN 'Yes' ELSE 'No' END AS "hidden gem", s.sources AS "signal source",
				    c.notes AS "analyst notes"
				FROM company c LEFT JOIN company_research r ON r.company_id = c.id
				    LEFT JOIN (SELECT company_id, count(*) AS number, string_agg(DISTINCT source_url, E'\\n') AS sources,
				        string_agg(description, '; ' ORDER BY id) FILTER (WHERE smart_category = 'S') AS s,
				        string_agg(description, '; ' ORDER BY id) FILTER (WHERE smart_category = 'M') AS m,
				        string_agg(description, '; ' ORDER BY id) FILTER (WHERE smart_category = 'A') AS a,
				        string_agg(description, '; ' ORDER BY id) FILTER (WHERE smart_category = 'R') AS r,
				        string_agg(description, '; ' ORDER BY id) FILTER (WHERE smart_category = 'T') AS t
				        FROM company_signal GROUP BY company_id) s ON s.company_id = c.id
				WHERE c.source <> 'TRACKER_IMPORT' ORDER BY c.id
				""".formatted(TIER));
	}

	List<Map<String, Object>> roles() {
		return rows("""
				SELECT c.name AS "company name", COALESCE(r.role_1, r.likely_hiring_need) AS "role 1", r.role_2 AS "role 2",
				    r.role_3 AS "role 3", r.core_problem AS "core problem", r.business_pain AS "business pain",
				    r.seniority AS "seniority level", r.fit_score AS "my fit score", r.fit_notes AS "notes customisation"
				FROM company c JOIN company_research r ON r.company_id = c.id
				WHERE c.source <> 'TRACKER_IMPORT' AND COALESCE(r.role_1, r.likely_hiring_need, r.fit_notes) IS NOT NULL ORDER BY c.id
				""");
	}

	List<Map<String, Object>> contacts() {
		return rows("""
				SELECT c.company AS "company name", c.role AS "target hiring manager", c.department AS "target function",
				    c.name AS "manager name", c.linkedin_url AS "linkedin profile", c.email AS "email address",
				    initcap(replace(c.source, '_', ' ')) AS "email tool used", c.mutual_connections AS "mutual connections",
				    c.common_ground AS "warm path",
				    CASE WHEN EXISTS (SELECT 1 FROM action a WHERE a.contact_id = c.id AND a.type = 'LINKEDIN_INVITE'
				        AND a.sent_at IS NOT NULL) THEN CASE WHEN c.connected THEN 'Yes' ELSE 'Pending' END ELSE 'No' END AS "connection requested",
				    CASE WHEN c.connected THEN 'Yes' ELSE 'No' END AS "connected",
				    CASE WHEN EXISTS (SELECT 1 FROM action a WHERE a.contact_id = c.id AND a.type IN ('LINKEDIN_MESSAGE', 'EMAIL')
				        AND a.sent_at IS NOT NULL) THEN 'Yes' ELSE 'No' END AS "message sent",
				    concat_ws('. ', c.notes, CASE WHEN c.do_not_contact_at IS NOT NULL THEN 'Does not want messages' END) AS "contact notes"
				FROM contact c ORDER BY c.id
				""");
	}

	List<Map<String, Object>> outreach() {
		return rows("""
				SELECT c.company AS "company name", c.name AS "contact name", %s AS "channel", %s AS "signal based hook",
				    COALESCE(a.subject, split_part(a.draft_text, E'\\n', 1)) AS "message subject", a.sent_at AS "date sent",
				    CASE WHEN a.reply IS NOT NULL THEN 'Yes' WHEN a.status = 'CLOSED' THEN 'No' ELSE 'Awaiting' END AS "response received",
				    COALESCE(a.reply_summary, CASE a.reply WHEN 'INTERESTED' THEN 'Interested' WHEN 'NOT_INTERESTED' THEN 'Not interested'
				        END) AS "response summary",
				    CASE WHEN a.interview_on IS NOT NULL THEN 'Yes' ELSE 'No' END AS "interview invited", a.interview_on AS "interview date",
				    CASE WHEN a.interview_on IS NOT NULL THEN 'Interview Scheduled' WHEN a.status = 'CLOSED' THEN 'Closed'
				        WHEN a.reply IS NOT NULL THEN 'Response Received' ELSE 'Sent' END AS "current stage",
				    a.next_step AS "next action", concat_ws('. ', a.notes, a.result) AS "outreach notes"
				FROM action a JOIN contact c ON c.id = a.contact_id WHERE a.sent_at IS NOT NULL ORDER BY a.sent_at, a.id
				""".formatted(CHANNEL, TITLES));
	}

	List<Map<String, Object>> nextSteps() {
		return rows("""
				SELECT 'JHA-' || a.id AS "action id", a.created_at AS "date", a.created_at AS "when",
				    COALESCE(c.company, (SELECT min(p.company) FROM action_job aj JOIN job_posting p ON p.id = aj.job_id
				                         WHERE aj.action_id = a.id)) AS "company",
				    c.name AS "contact",
				    CASE a.type WHEN 'APPLY' THEN 'Apply: ' WHEN 'LINKEDIN_INVITE' THEN 'Invite about: ' ELSE 'Write about: ' END || %s AS "action",
				    %s AS "channel", initcap(replace(a.type, '_', ' ')) AS "type",
				    CASE a.status WHEN 'PROPOSED' THEN 'To do' WHEN 'FAILED' THEN 'To do' WHEN 'DONE' THEN 'Done' WHEN 'REJECTED' THEN 'Skipped'
				        WHEN 'CLOSED' THEN 'Closed' ELSE 'Waiting' END AS "status",
				    COALESCE(a.draft_text, a.result) AS "draft notes"
				FROM action a LEFT JOIN contact c ON c.id = a.contact_id ORDER BY a.id
				""".formatted(TITLES, CHANNEL));
	}

	List<Map<String, Object>> research() {
		return rows("""
				SELECT c.name AS "company", r.whats_happening AS "1", r.why_now AS "2", r.signals_to_hiring AS "3",
				    r.problems_capabilities AS "4",
				    concat_ws('; ', c.hiring_probability, c.hiring_timeline, r.hiring_outlook) AS "5",
				    COALESCE(r.roles_outlook, r.likely_hiring_need) AS "6", r.who_to_approach AS "7", r.outreach_angles AS "8",
				    r.red_flags AS "9", initcap(replace(c.remote_model, '_', ' ')) AS "remote model", %s AS "priority tier",
				    COALESCE(r.sources, (SELECT string_agg(DISTINCT s.source_url, E'\\n') FROM company_signal s WHERE s.company_id = c.id)) AS "sources"
				FROM company c JOIN company_research r ON r.company_id = c.id
				WHERE c.source <> 'TRACKER_IMPORT' ORDER BY c.id
				""".formatted(TIER));
	}

	private List<Map<String, Object>> rows(String sql) {
		return jdbcClient.sql(sql).query((rs, rowNum) -> row(rs)).list();
	}

	private static Map<String, Object> row(ResultSet rs) throws SQLException {
		ResultSetMetaData columns = rs.getMetaData();
		Map<String, Object> row = new LinkedHashMap<>();
		for (int i = 1; i <= columns.getColumnCount(); i++) {
			Object value = switch (rs.getObject(i)) {
				case Timestamp time -> BusinessTime.dateOf(time.toInstant());
				case java.sql.Date day -> day.toLocalDate();
				case null -> null;
				case Number number -> number;
				case LocalDate day -> day;
				case Object other -> other.toString().isBlank() ? null : other.toString();
			};
			row.put(columns.getColumnLabel(i), value);
		}
		return row;
	}

}
