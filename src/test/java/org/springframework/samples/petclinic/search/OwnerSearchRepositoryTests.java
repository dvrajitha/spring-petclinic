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

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.OwnerRepository;
import org.springframework.samples.petclinic.owner.Pet;

/**
 * Tests for {@link OwnerSearchRepository} against the H2 sample data.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(OwnerSearchRepository.class)
class OwnerSearchRepositoryTests {

	@Autowired
	private OwnerSearchRepository ownerSearch;

	@Autowired
	private OwnerRepository owners;

	@Test
	void emptyCriteriaReturnsAllOwners() {
		Page<OwnerSearchResult> page = ownerSearch.search(PetSearchCriteria.empty(), PageRequest.of(0, 50));
		assertThat(page.getTotalElements()).isEqualTo(10);
		assertThat(page.getContent()).allMatch(result -> result.matchedPets().isEmpty());
	}

	@Test
	void cityIsCaseInsensitive() {
		assertThat(rows(criteria().ownerCity("madison"))).containsExactly("Escobito:", "Franklin:", "McTavish:",
				"Schroeder:");
	}

	@Test
	void petTypeAndCityCombine() {
		assertThat(rows(criteria().petType("dog").ownerCity("Madison"))).containsExactly("Escobito:Mulligan");
	}

	@Test
	void ownerAppearsOnceWithAllMatchedPets() {
		assertThat(rows(criteria().petType("cat"))).containsExactly("Coleman:Max,Samantha", "Estaban:Sly",
				"Franklin:Leo");
	}

	@Test
	void ownerNameMatchesOwnerNotPet() {
		assertThat(rows(criteria().ownerName("george"))).containsExactly("Franklin:");
		assertThat(rows(criteria().ownerName("dav"))).containsExactly("Davis:", "Davis:", "Schroeder:");
		List<OwnerSearchResult> davis = ownerSearch.search(criteria().ownerName("dav").build(), PageRequest.of(0, 50))
			.getContent();
		assertThat(davis).extracting(result -> result.owner().getFirstName())
			.containsExactly("Betty", "Harold", "David");
	}

	@Test
	void petNameMatchesPetNotOwner() {
		assertThat(rows(criteria().petName("GEORGE"))).containsExactly("McTavish:George");
	}

	@Test
	void visitConditionsApplyToTheSameVisit() {
		assertThat(rows(criteria().visitKeyword("SPAYED").visitedFrom(LocalDate.of(2013, 1, 4))))
			.containsExactly("Coleman:Samantha");
		assertThat(rows(criteria().visitKeyword("SPAYED").visitedFrom(LocalDate.of(2013, 1, 5)))).isEmpty();
	}

	@Test
	void severalMatchingVisitsCountOnce() {
		PetSearchCriteria criteria = criteria().visitedFrom(LocalDate.of(2013, 1, 1)).build();
		assertThat(rows(criteria)).containsExactly("Coleman:Max,Samantha");
		assertThat(ownerSearch.search(criteria, PageRequest.of(0, 50)).getTotalElements()).isEqualTo(1);
	}

	@Test
	void birthDateBoundsAreInclusive() {
		assertThat(rows(criteria().bornTo(LocalDate.of(2007, 2, 24)))).containsExactly("Escobito:Mulligan");
	}

	@Test
	void pagingCountsOwners() {
		Page<OwnerSearchResult> page = ownerSearch.search(criteria().ownerCity("Madison").build(),
				PageRequest.of(0, 2));
		assertThat(page.getTotalElements()).isEqualTo(4);
		assertThat(page.getTotalPages()).isEqualTo(2);
		assertThat(page.getContent()).extracting(this::row).containsExactly("Escobito:", "Franklin:");
	}

	@Test
	void ownerWithoutPetsMatchesOwnerOnlySearch() {
		Owner owner = new Owner();
		owner.setFirstName("Nora");
		owner.setLastName("Petless");
		owner.setAddress("1 Main St.");
		owner.setCity("Madison");
		owner.setTelephone("6085550000");
		owners.save(owner);

		assertThat(
				ownerSearch.search(criteria().ownerCity("Madison").build(), PageRequest.of(0, 50)).getTotalElements())
			.isEqualTo(5);
		assertThat(ownerSearch.search(criteria().ownerCity("Madison").petType("dog").build(), PageRequest.of(0, 50))
			.getTotalElements()).isEqualTo(1);
	}

	@Test
	void labelledValuesListsOnlySetFields() {
		PetSearchCriteria criteria = criteria().petType("dog").visitedFrom(LocalDate.of(2013, 1, 1)).build();
		assertThat(criteria.labelledValues()).containsExactly(
				org.assertj.core.api.Assertions.entry("nlSearch.criteria.petType", "dog"),
				org.assertj.core.api.Assertions.entry("nlSearch.criteria.visitedFrom", "2013-01-01"));
		assertThat(criteria.hasPetFilters()).isTrue();
		assertThat(PetSearchCriteria.byOwnerName("x").hasPetFilters()).isFalse();
	}

	private List<String> rows(CriteriaBuilder builder) {
		return rows(builder.build());
	}

	private List<String> rows(PetSearchCriteria criteria) {
		return ownerSearch.search(criteria, PageRequest.of(0, 50)).getContent().stream().map(this::row).toList();
	}

	private String row(OwnerSearchResult result) {
		return result.owner().getLastName() + ":"
				+ result.matchedPets().stream().map(Pet::getName).collect(Collectors.joining(","));
	}

	static CriteriaBuilder criteria() {
		return new CriteriaBuilder();
	}

	/**
	 * Test-side builder so each test names only the fields it sets.
	 */
	static final class CriteriaBuilder {

		private String ownerName;

		private String ownerCity;

		private String petName;

		private String petType;

		private LocalDate bornFrom;

		private LocalDate bornTo;

		private LocalDate visitedFrom;

		private LocalDate visitedTo;

		private String visitKeyword;

		CriteriaBuilder ownerName(String value) {
			this.ownerName = value;
			return this;
		}

		CriteriaBuilder ownerCity(String value) {
			this.ownerCity = value;
			return this;
		}

		CriteriaBuilder petName(String value) {
			this.petName = value;
			return this;
		}

		CriteriaBuilder petType(String value) {
			this.petType = value;
			return this;
		}

		CriteriaBuilder bornFrom(LocalDate value) {
			this.bornFrom = value;
			return this;
		}

		CriteriaBuilder bornTo(LocalDate value) {
			this.bornTo = value;
			return this;
		}

		CriteriaBuilder visitedFrom(LocalDate value) {
			this.visitedFrom = value;
			return this;
		}

		CriteriaBuilder visitedTo(LocalDate value) {
			this.visitedTo = value;
			return this;
		}

		CriteriaBuilder visitKeyword(String value) {
			this.visitKeyword = value;
			return this;
		}

		PetSearchCriteria build() {
			return new PetSearchCriteria(ownerName, ownerCity, petName, petType, bornFrom, bornTo, visitedFrom,
					visitedTo, visitKeyword);
		}

	}

}
