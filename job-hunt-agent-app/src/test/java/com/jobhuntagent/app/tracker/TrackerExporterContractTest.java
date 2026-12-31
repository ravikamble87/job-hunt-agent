package com.jobhuntagent.app.tracker;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import com.jobhuntagent.app.settings.PathSettings;
import org.mockito.Mockito;

import org.springframework.beans.factory.annotation.Autowired;

class TrackerExporterContractTest extends ExporterContractTest {

	@Autowired
	private ExportRows rows;

	@Override
	Exporter exporter(Path tracker, Path output) {
		PathSettings paths = Mockito.mock(PathSettings.class);
		Mockito.when(paths.trackerFile()).thenReturn(tracker);
		Mockito.when(paths.outputFolder()).thenReturn(output);
		return new TrackerExporter(paths, rows, Clock.fixed(Instant.parse("2026-12-18T19:30:00Z"), ZoneOffset.UTC));
	}

}
