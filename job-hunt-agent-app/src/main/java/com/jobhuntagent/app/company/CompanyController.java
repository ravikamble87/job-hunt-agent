package com.jobhuntagent.app.company;

import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanyStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/companies")
class CompanyController {

	private final CompanyQueries queries;

	CompanyController(CompanyQueries queries) {
		this.queries = queries;
	}

	@GetMapping
	CompanyPage companies(@RequestParam(required = false) CompanyBucket bucket,
			@RequestParam(required = false) String segment, @RequestParam(required = false) CompanyStatus status,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
		return queries.find(bucket, segment, status, page, size);
	}

	@GetMapping("/{id}")
	ResponseEntity<CompanyDetails> company(@PathVariable long id) {
		return ResponseEntity.of(queries.findById(id));
	}

}
