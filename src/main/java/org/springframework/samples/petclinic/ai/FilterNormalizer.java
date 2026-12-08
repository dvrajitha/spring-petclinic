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
package org.springframework.samples.petclinic.ai;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import org.springframework.samples.petclinic.search.InterpretedQuery;
import org.springframework.samples.petclinic.search.PetSearchCriteria;

/**
 * Validates the model's raw filters in plain Java. Anything the app cannot use (an
 * unknown pet type, a date that is not ISO, text that is too long) is dropped and
 * reported instead of reaching the query.
 */
public final class FilterNormalizer {

	static final int MAX_TEXT_LENGTH = 80;

	private FilterNormalizer() {
	}

	public static InterpretedQuery normalize(ExtractedFilters filters, Collection<String> knownPetTypes) {
		List<String> ignored = new ArrayList<>();
		PetSearchCriteria criteria = new PetSearchCriteria(text("ownerName", filters.ownerName(), ignored),
				text("ownerCity", filters.ownerCity(), ignored), text("petName", filters.petName(), ignored),
				petType(filters.petType(), knownPetTypes, ignored), date("bornFrom", filters.bornFrom(), ignored),
				date("bornTo", filters.bornTo(), ignored), date("visitedFrom", filters.visitedFrom(), ignored),
				date("visitedTo", filters.visitedTo(), ignored), text("visitKeyword", filters.visitKeyword(), ignored));
		return new InterpretedQuery(criteria, ignored);
	}

	private static String text(String field, String value, List<String> ignored) {
		String trimmed = trim(value);
		if (trimmed != null && trimmed.length() > MAX_TEXT_LENGTH) {
			ignored.add(field + "=" + trimmed.substring(0, MAX_TEXT_LENGTH) + "...");
			return null;
		}
		return trimmed;
	}

	private static String petType(String value, Collection<String> knownPetTypes, List<String> ignored) {
		String trimmed = trim(value);
		if (trimmed == null) {
			return null;
		}
		String lower = trimmed.toLowerCase(Locale.ROOT);
		if (knownPetTypes.stream().noneMatch(type -> type.equalsIgnoreCase(lower))) {
			ignored.add("petType=" + trimmed);
			return null;
		}
		return lower;
	}

	private static LocalDate date(String field, String value, List<String> ignored) {
		String trimmed = trim(value);
		if (trimmed == null) {
			return null;
		}
		try {
			return LocalDate.parse(trimmed);
		}
		catch (DateTimeParseException ex) {
			ignored.add(field + "=" + trimmed);
			return null;
		}
	}

	private static String trim(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.strip();
	}

}
