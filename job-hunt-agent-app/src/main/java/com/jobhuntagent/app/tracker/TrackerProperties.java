package com.jobhuntagent.app.tracker;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code xlsxPath} is empty when TRACKER_XLSX_PATH is not set; only the import needs it. */
@ConfigurationProperties("app.tracker")
record TrackerProperties(String xlsxPath) {
}
