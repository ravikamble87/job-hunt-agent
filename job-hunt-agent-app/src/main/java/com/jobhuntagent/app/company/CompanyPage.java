package com.jobhuntagent.app.company;

import java.util.List;

/** One page of companies; {@code page} starts at 0. */
record CompanyPage(List<CompanyView> items, int page, int size, long totalItems) {
}
