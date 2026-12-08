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

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Typed search filters for finding owners by owner, pet and visit details. A {@code null}
 * field means "not specified". String matches are case-insensitive and date bounds are
 * inclusive.
 *
 * @param ownerName start of the owner's first or last name
 * @param ownerCity the owner's city
 * @param petName a pet's name
 * @param petType a pet type name, such as {@code dog}
 * @param bornFrom earliest pet birth date
 * @param bornTo latest pet birth date
 * @param visitedFrom earliest visit date
 * @param visitedTo latest visit date
 * @param visitKeyword text to find in a visit description
 */
public record PetSearchCriteria(String ownerName, String ownerCity, String petName, String petType, LocalDate bornFrom,
		LocalDate bornTo, LocalDate visitedFrom, LocalDate visitedTo, String visitKeyword) {

	private static final String LABEL_PREFIX = "nlSearch.criteria.";

	public static PetSearchCriteria empty() {
		return new PetSearchCriteria(null, null, null, null, null, null, null, null, null);
	}

	public static PetSearchCriteria byOwnerName(String name) {
		return new PetSearchCriteria(name, null, null, null, null, null, null, null, null);
	}

	public boolean isEmpty() {
		return labelledValues().isEmpty();
	}

	/**
	 * Whether any filter applies to pets or their visits, as opposed to owners only.
	 */
	public boolean hasPetFilters() {
		return petName != null || petType != null || bornFrom != null || bornTo != null || hasVisitFilters();
	}

	boolean hasVisitFilters() {
		return visitedFrom != null || visitedTo != null || visitKeyword != null;
	}

	/**
	 * The fields that are set, in field order, keyed by their message key.
	 */
	public Map<String, String> labelledValues() {
		Map<String, String> values = new LinkedHashMap<>();
		put(values, "ownerName", ownerName);
		put(values, "ownerCity", ownerCity);
		put(values, "petName", petName);
		put(values, "petType", petType);
		put(values, "bornFrom", bornFrom);
		put(values, "bornTo", bornTo);
		put(values, "visitedFrom", visitedFrom);
		put(values, "visitedTo", visitedTo);
		put(values, "visitKeyword", visitKeyword);
		return values;
	}

	private static void put(Map<String, String> values, String field, Object value) {
		if (value != null) {
			values.put(LABEL_PREFIX + field, value.toString());
		}
	}

}
