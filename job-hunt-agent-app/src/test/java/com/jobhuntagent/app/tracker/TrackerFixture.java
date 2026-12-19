package com.jobhuntagent.app.tracker;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Builds a small tracker with the layout of the real one and made-up companies. */
class TrackerFixture {

	private static final Object[] HEAT_HEADINGS = { "Rank", "Company Name", "Industry / Sector",
			"S – Strategic Moves\n(Funding/M&A/IPO)", "M – Market Expansion\n(New markets/geo)",
			"A – Aggressive Hiring\n(JDs / leadership)", "R – Revenue Signals\n(Partnerships/launches)",
			"T – Talent Influx\n(Senior hires/restructure)", "Other Signals Observed", "Signal Score\n(1–10)",
			"Priority Tier\n(Immediate/Monitor/Early)", "Hidden Gem?\n(Yes/No)", "Signal Source / URL",
			"Analyst Notes" };

	private static final Object[] RESEARCH_HEADINGS = { "Rank", "Company", "3. S.M.A.R.T signals",
			"5. Hiring probability (1–10) & timeline", "Remote model (Accelerator 9)", "Priority tier" };

	private final XSSFWorkbook workbook = new XSSFWorkbook();

	private final Sheet heat = workbook.createSheet("\uD83C\uDFAF Company Heat Signals");

	private final Sheet research = workbook.createSheet("\uD83E\uDDE0 Deep Company Research");

	TrackerFixture() {
		addRow(heat, "Targeting dashboard");
		addRow(heat, "COMPANY INFO");
		addRow(heat, HEAT_HEADINGS);
		addRow(research, "Deep research");
		addRow(research, RESEARCH_HEADINGS);
	}

	/** Adds a row with one signal, in the Strategic Moves column. */
	TrackerFixture heat(String name, Object score, String tier, String strategicSignal) {
		return heatRow(1, name, "FinTech", strategicSignal, "—", "—", "—", "—", "Not imported", score, tier, "No",
				"https://example.com/news", "Some notes");
	}

	TrackerFixture heatRow(Object... cells) {
		addRow(heat, cells);
		return this;
	}

	TrackerFixture research(String name, Object probability, String remoteModel, String tier) {
		addRow(research, 1, name, "Not imported", probability, remoteModel, tier);
		return this;
	}

	XSSFWorkbook workbook() {
		return workbook;
	}

	Path writeTo(Path file) {
		try (OutputStream out = Files.newOutputStream(file)) {
			workbook.write(out);
			return file;
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static void addRow(Sheet sheet, Object... cells) {
		Row row = sheet.createRow(sheet.getPhysicalNumberOfRows());
		for (int i = 0; i < cells.length; i++) {
			if (cells[i] instanceof Number number) {
				row.createCell(i).setCellValue(number.doubleValue());
			}
			else if (cells[i] != null) {
				row.createCell(i).setCellValue(cells[i].toString());
			}
		}
	}

}
