package com.jobhuntagent.app.tracker;

import com.jobhuntagent.domain.SmartCategory;

record TrackerSignal(SmartCategory category, String description, String sourceUrl) {
}
