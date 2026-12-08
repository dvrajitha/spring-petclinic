/*
 * Copyright 2012-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.search;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Smart search: a plain-English question becomes typed filters, and the results are
 * owners with the pets that matched. When AI is off or the interpreter fails, the page
 * still works as a name search on the raw text.
 */
@Controller
class SearchController {

	static final int MAX_QUERY_LENGTH = 300;

	private static final int PAGE_SIZE = 5;

	private static final Logger logger = LoggerFactory.getLogger(SearchController.class);

	private final ObjectProvider<QueryInterpreter> interpreter;

	private final OwnerSearchRepository ownerSearch;

	SearchController(ObjectProvider<QueryInterpreter> interpreter, OwnerSearchRepository ownerSearch) {
		this.interpreter = interpreter;
		this.ownerSearch = ownerSearch;
	}

	@GetMapping("/search")
	String search(@RequestParam(required = false) String q, @RequestParam(defaultValue = "1") int page, Model model) {
		if (q == null || q.isBlank()) {
			return "redirect:/owners/find";
		}
		String query = q.strip();
		model.addAttribute("q", query);
		if (query.length() > MAX_QUERY_LENGTH) {
			model.addAttribute("error", "nlSearch.tooLong");
			model.addAttribute("results", List.of());
			return "search/searchResults";
		}

		InterpretedQuery interpreted = interpret(query);
		// No interpreter, a failure, or no usable filters: fall back to a name search
		// rather than listing every owner as if it were a smart-search result.
		String fallbackReason = null;
		if (interpreted == null) {
			fallbackReason = "nlSearch.fallback";
		}
		else if (interpreted.criteria().isEmpty()) {
			fallbackReason = "nlSearch.notUnderstood";
		}
		boolean fallback = (fallbackReason != null);
		PetSearchCriteria criteria = fallback ? PetSearchCriteria.byOwnerName(query) : interpreted.criteria();

		int currentPage = Math.max(page, 1);
		Page<OwnerSearchResult> results = ownerSearch.search(criteria, PageRequest.of(currentPage - 1, PAGE_SIZE));

		model.addAttribute("fallback", fallback);
		model.addAttribute("fallbackReason", fallbackReason);
		model.addAttribute("criteria", fallback ? Map.of() : criteria.labelledValues());
		model.addAttribute("hasPetFilters", criteria.hasPetFilters());
		model.addAttribute("ignored", (interpreted != null) ? interpreted.ignored() : List.of());
		model.addAttribute("results", results.getContent());
		model.addAttribute("currentPage", currentPage);
		model.addAttribute("totalPages", results.getTotalPages());
		model.addAttribute("totalItems", results.getTotalElements());
		return "search/searchResults";
	}

	private InterpretedQuery interpret(String query) {
		QueryInterpreter available = interpreter.getIfAvailable();
		if (available == null) {
			return null;
		}
		try {
			return available.interpret(query);
		}
		catch (RuntimeException ex) {
			logger.warn("Smart search unavailable, falling back to name search: {}", ex.getMessage());
			return null;
		}
	}

}
