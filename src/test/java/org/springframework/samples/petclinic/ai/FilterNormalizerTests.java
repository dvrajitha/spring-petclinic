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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.samples.petclinic.search.InterpretedQuery;

/**
 * Tests for {@link FilterNormalizer}.
 */
class FilterNormalizerTests {

	private static final List<String> PET_TYPES = List.of("cat", "dog", "lizard", "snake", "bird", "hamster");

	@Test
	void blankFieldsBecomeNull() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", "", "", "", "", "", ""), PET_TYPES);
		assertThat(result.criteria().isEmpty()).isTrue();
		assertThat(result.ignored()).isEmpty();
	}

	@Test
	void petTypeIsMatchedCaseInsensitively() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", " Dog ", "", "", "", "", ""),
				PET_TYPES);
		assertThat(result.criteria().petType()).isEqualTo("dog");
	}

	@Test
	void unknownPetTypeIsIgnored() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", "puppy", "", "", "", "", ""),
				PET_TYPES);
		assertThat(result.criteria().petType()).isNull();
		assertThat(result.ignored()).containsExactly("petType=puppy");
	}

	@Test
	void validDatesAreParsed() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", "", "", "", "2013-01-01", "", ""),
				PET_TYPES);
		assertThat(result.criteria().visitedFrom()).isEqualTo(LocalDate.of(2013, 1, 1));
	}

	@Test
	void invalidDateIsIgnored() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", "", "", "next week", "", "", ""),
				PET_TYPES);
		assertThat(result.criteria().bornTo()).isNull();
		assertThat(result.ignored()).containsExactly("bornTo=next week");
	}

	@Test
	void overlongTextIsIgnored() {
		InterpretedQuery result = FilterNormalizer.normalize(filters("", "", "", "", "", "", "", "", "x".repeat(81)),
				PET_TYPES);
		assertThat(result.criteria().visitKeyword()).isNull();
		assertThat(result.ignored()).hasSize(1);
	}

	private static ExtractedFilters filters(String ownerName, String ownerCity, String petName, String petType,
			String bornFrom, String bornTo, String visitedFrom, String visitedTo, String visitKeyword) {
		return new ExtractedFilters(ownerName, ownerCity, petName, petType, bornFrom, bornTo, visitedFrom, visitedTo,
				visitKeyword);
	}

}
