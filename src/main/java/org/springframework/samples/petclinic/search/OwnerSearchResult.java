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

import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.Pet;

/**
 * One search result: an owner and the pets that matched the pet or visit filters.
 *
 * @param owner the matching owner, with all of their pets
 * @param matchedPets the owner's pets that met the pet and visit filters, in the order of
 * {@link Owner#getPets()}; empty when the search had no pet or visit filters
 */
public record OwnerSearchResult(Owner owner, List<Pet> matchedPets) {

	public boolean isMatched(Pet pet) {
		return matchedPets.contains(pet);
	}

}
