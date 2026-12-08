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

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape the model fills in. Every field is a string, and an empty string means
 * "not mentioned". {@link FilterNormalizer} turns it into typed criteria.
 *
 * @param ownerName start of the owner's first or last name
 * @param ownerCity the owner's city
 * @param petName a pet's name
 * @param petType a pet type name
 * @param bornFrom earliest pet birth date
 * @param bornTo latest pet birth date
 * @param visitedFrom earliest visit date
 * @param visitedTo latest visit date
 * @param visitKeyword text to find in visit descriptions
 */
public record ExtractedFilters(
		@JsonPropertyDescription("Start of the owner's first or last name, never a pet's name. Empty string if not mentioned.") String ownerName,
		@JsonPropertyDescription("The owner's city. Empty string if not mentioned.") String ownerCity,
		@JsonPropertyDescription("A pet's name. Empty string if not mentioned.") String petName,
		@JsonPropertyDescription("A pet type from the known pet types, singular and lower case. Empty string if not mentioned.") String petType,
		@JsonPropertyDescription("Earliest pet birth date as an ISO date yyyy-MM-dd, inclusive. Empty string if not mentioned.") String bornFrom,
		@JsonPropertyDescription("Latest pet birth date as an ISO date yyyy-MM-dd, inclusive. Empty string if not mentioned.") String bornTo,
		@JsonPropertyDescription("Earliest visit date as an ISO date yyyy-MM-dd, inclusive. Empty string if not mentioned.") String visitedFrom,
		@JsonPropertyDescription("Latest visit date as an ISO date yyyy-MM-dd, inclusive. Empty string if not mentioned.") String visitedTo,
		@JsonPropertyDescription("One word or short phrase to find in visit descriptions, such as rabies. Empty string if not mentioned.") String visitKeyword) {

}
