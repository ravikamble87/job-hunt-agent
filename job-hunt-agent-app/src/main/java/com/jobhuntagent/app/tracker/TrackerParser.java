package com.jobhuntagent.app.tracker;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jobhuntagent.app.tracker.TrackerContent.SkippedRow;
import com.jobhuntagent.app.tracker.TrackerContent.UnparsableCell;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.RemoteModel;
import com.jobhuntagent.domain.SmartCategory;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * Turns the two sheets into companies. A value that is not clearly understood is reported
 * and left out, never guessed. Holds the state of one import, so use a new one each time.
 */
class TrackerParser {

	static final String HEAT_SIGNALS = "Company Heat Signals";

	static final String DEEP_RESEARCH = "Deep Company Research";

	private static final String SEGMENT = "Industry / Sector";

	private static final String SIGNAL_SCORE = "Signal Score";

	private static final String PRIORITY = "Priority tier";

	private static final String HIDDEN_GEM = "Hidden Gem";

	private static final String SIGNAL_SOURCE = "Signal Source";

	private static final String NOTES = "Analyst Notes";

	private static final String HIRING_PROBABILITY = "Hiring probability";

	private static final String REMOTE_MODEL = "Remote model";

	private static final Map<String, SmartCategory> SIGNAL_COLUMNS = signalColumns();

	private static final Map<String, CompanyBucket> BUCKETS = Map.of(
			"target immediately", CompanyBucket.TARGET_IMMEDIATELY,
			"monitor closely", CompanyBucket.MONITOR_CLOSELY,
			"early signal", CompanyBucket.EARLY_SIGNAL);

	private static final Map<String, RemoteModel> REMOTE_MODELS = Map.of(
			"remote-first", RemoteModel.REMOTE_FIRST,
			"fully distributed", RemoteModel.FULLY_DISTRIBUTED,
			"remote-friendly", RemoteModel.REMOTE_FRIENDLY,
			"hybrid-friendly", RemoteModel.HYBRID_FRIENDLY);

	private static final Map<String, Boolean> YES_NO = Map.of("yes", true, "no", false);

	/** A label, optionally followed by a remark in brackets: "Hybrid-Friendly (Pune)". */
	private static final Pattern LABEL_WITH_REMARK = Pattern.compile("(?<label>[^(]+?)\\s*(?:\\(.*\\))?");

	/** From the first " – " or "(" on: usually a location or unit rather than the company. */
	private static final Pattern NAME_SUFFIX = Pattern.compile("(?:\\s[-–—]\\s|\\s*\\().*");

	/** Length of company.name and company.segment. */
	private static final int MAX_LENGTH = 200;

	private final Map<String, HeatRow> heatRows = new LinkedHashMap<>();

	private final Map<String, ResearchRow> researchRows = new LinkedHashMap<>();

	private final List<SkippedRow> skippedRows = new ArrayList<>();

	private final List<UnparsableCell> unparsableCells = new ArrayList<>();

	private int rowsRead;

	private record HeatRow(String name, String segment, ScoreCell score, CompanyBucket bucket, Boolean hiddenGem,
			String notes, List<TrackerSignal> signals) {
	}

	private record ResearchRow(String name, ScoreCell probability, RemoteModel remoteModel, CompanyBucket bucket) {
	}

	void readHeatSignals(Sheet sheet) {
		List<String> headings = new ArrayList<>(SIGNAL_COLUMNS.keySet());
		headings.addAll(List.of(SEGMENT, SIGNAL_SCORE, PRIORITY, HIDDEN_GEM, SIGNAL_SOURCE, NOTES));
		TrackerTable table = new TrackerTable(sheet, HEAT_SIGNALS, "Company Name", headings);

		readRows(table, "Company Name", heatRows, (name, row) -> new HeatRow(name,
				parse(table, row, SEGMENT, TrackerParser::segment, "over 200 characters"),
				parse(table, row, SIGNAL_SCORE, ScoreCell::parse, "expected a score from 1 to 10"),
				bucket(table, row),
				parse(table, row, HIDDEN_GEM, text -> lookUp(YES_NO, text), "expected Yes or No"),
				table.text(row, NOTES),
				signals(table, row)));
	}

	void readDeepResearch(Sheet sheet) {
		TrackerTable table = new TrackerTable(sheet, DEEP_RESEARCH, "Company",
				List.of(HIRING_PROBABILITY, REMOTE_MODEL, PRIORITY));

		readRows(table, "Company", researchRows, (name, row) -> new ResearchRow(name,
				parse(table, row, HIRING_PROBABILITY, ScoreCell::parse, "expected a score from 1 to 10 - timeline"),
				parse(table, row, REMOTE_MODEL, TrackerParser::remoteModel, "not one of the four remote models"),
				bucket(table, row)));
	}

	TrackerContent content() {
		List<TrackerCompany> companies = new ArrayList<>();
		heatRows.forEach((key, heat) -> companies.add(merge(heat, researchRows.get(key))));
		researchRows.forEach((key, research) -> {
			if (!heatRows.containsKey(key)) {
				companies.add(toCompany(research));
			}
		});
		return new TrackerContent(rowsRead, List.copyOf(companies), List.copyOf(skippedRows),
				List.copyOf(unparsableCells), possibleDuplicates());
	}

	private <T> void readRows(TrackerTable table, String nameHeading, Map<String, T> target,
			BiFunction<String, Row, T> mapper) {
		Map<String, Integer> rowNumbers = new LinkedHashMap<>();
		for (Row row : table.dataRows()) {
			rowsRead++;
			int rowNumber = row.getRowNum() + 1;
			String text = table.text(row, nameHeading);
			if (text == null) {
				skippedRows.add(new SkippedRow(table.name(), rowNumber, "no company name"));
				continue;
			}
			String name = CellText.normalise(text);
			if (name.length() > MAX_LENGTH) {
				skippedRows.add(new SkippedRow(table.name(), rowNumber, "company name is over 200 characters"));
				continue;
			}
			Integer firstRow = rowNumbers.putIfAbsent(CellText.key(name), rowNumber);
			if (firstRow != null) {
				skippedRows.add(new SkippedRow(table.name(), rowNumber, "same company as row " + firstRow));
				continue;
			}
			target.put(CellText.key(name), mapper.apply(name, row));
		}
	}

	/** Heat Signals decides the bucket; the timeline is researched, so there the other sheet does. */
	private static TrackerCompany merge(HeatRow heat, ResearchRow research) {
		ScoreCell signal = heat.score();
		ScoreCell probability = research == null ? null : research.probability();
		RemoteModel remoteModel = research == null ? null : research.remoteModel();
		CompanyBucket bucket = heat.bucket() == null && research != null ? research.bucket() : heat.bucket();
		String timeline = timeline(probability) == null ? timeline(signal) : timeline(probability);
		return new TrackerCompany(heat.name(), heat.segment(), remoteModel, bucket, heat.hiddenGem(), score(signal),
				score(probability), timeline, heat.notes(), heat.signals());
	}

	private static TrackerCompany toCompany(ResearchRow research) {
		return new TrackerCompany(research.name(), null, research.remoteModel(), research.bucket(), null, null,
				score(research.probability()), timeline(research.probability()), null, List.of());
	}

	private static BigDecimal score(ScoreCell cell) {
		return cell == null ? null : cell.score();
	}

	private static String timeline(ScoreCell cell) {
		return cell == null ? null : cell.timeline();
	}

	/** Groups names that are in one sheet only and share their first part with one in the other. */
	private List<List<String>> possibleDuplicates() {
		Map<String, List<String>> onlyInHeat = new LinkedHashMap<>();
		heatRows.forEach((key, heat) -> {
			if (!researchRows.containsKey(key)) {
				onlyInHeat.computeIfAbsent(firstPart(heat.name()), ignored -> new ArrayList<>()).add(heat.name());
			}
		});
		Map<String, List<String>> groups = new LinkedHashMap<>();
		researchRows.forEach((key, research) -> {
			String firstPart = firstPart(research.name());
			if (!heatRows.containsKey(key) && onlyInHeat.containsKey(firstPart)) {
				groups.computeIfAbsent(firstPart, onlyInHeat::get).add(research.name());
			}
		});
		return groups.values().stream().map(List::copyOf).toList();
	}

	private static String firstPart(String name) {
		return NAME_SUFFIX.matcher(CellText.key(name)).replaceFirst("");
	}

	private CompanyBucket bucket(TrackerTable table, Row row) {
		return parse(table, row, PRIORITY, text -> lookUp(BUCKETS, text), "not one of the three priority tiers");
	}

	private static Optional<String> segment(String text) {
		return Optional.of(CellText.normalise(text)).filter(segment -> segment.length() <= MAX_LENGTH);
	}

	private static Optional<RemoteModel> remoteModel(String text) {
		Matcher matcher = LABEL_WITH_REMARK.matcher(CellText.normalise(text));
		return matcher.matches() ? lookUp(REMOTE_MODELS, matcher.group("label")) : Optional.empty();
	}

	private static List<TrackerSignal> signals(TrackerTable table, Row row) {
		String source = table.text(row, SIGNAL_SOURCE);
		List<TrackerSignal> signals = new ArrayList<>();
		SIGNAL_COLUMNS.forEach((heading, category) -> {
			String description = table.text(row, heading);
			if (description != null) {
				signals.add(new TrackerSignal(category, description, source));
			}
		});
		return List.copyOf(signals);
	}

	private static <T> Optional<T> lookUp(Map<String, T> values, String text) {
		return Optional.ofNullable(values.get(CellText.key(text)));
	}

	/** Null for a blank cell; also null, but reported, for a value the parser rejects. */
	private <T> T parse(TrackerTable table, Row row, String heading, Function<String, Optional<T>> parser,
			String reason) {
		String text = table.text(row, heading);
		if (text == null) {
			return null;
		}
		Optional<T> value = parser.apply(text);
		if (value.isEmpty()) {
			unparsableCells.add(new UnparsableCell(table.name(), row.getRowNum() + 1, heading, text, reason));
		}
		return value.orElse(null);
	}

	private static Map<String, SmartCategory> signalColumns() {
		Map<String, SmartCategory> columns = new LinkedHashMap<>();
		columns.put("Strategic Moves", SmartCategory.S);
		columns.put("Market Expansion", SmartCategory.M);
		columns.put("Aggressive Hiring", SmartCategory.A);
		columns.put("Revenue Signals", SmartCategory.R);
		columns.put("Talent Influx", SmartCategory.T);
		return columns;
	}

}
