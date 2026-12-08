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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.Pet;
import org.springframework.samples.petclinic.owner.PetType;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Tests for {@link SearchController} with a query interpreter available.
 */
@WebMvcTest(SearchController.class)
@DisabledInNativeImage
@DisabledInAotMode
class SearchControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private QueryInterpreter interpreter;

	@MockitoBean
	private OwnerSearchRepository ownerSearch;

	@BeforeEach
	void setup() {
		given(ownerSearch.search(any(), any()))
			.willAnswer(invocation -> new PageImpl<>(List.of(escobito()), invocation.getArgument(1), 1));
	}

	@Test
	void blankQueryRedirectsToFindOwners() throws Exception {
		mockMvc.perform(get("/search").param("q", " ")).andExpect(redirectedUrl("/owners/find"));
		verifyNoInteractions(interpreter);
	}

	@Test
	void tooLongQueryIsRejected() throws Exception {
		mockMvc.perform(get("/search").param("q", "a".repeat(301)))
			.andExpect(status().isOk())
			.andExpect(model().attribute("error", "nlSearch.tooLong"));
		verifyNoInteractions(interpreter);
	}

	@Test
	void interpretedCriteriaAreShown() throws Exception {
		given(interpreter.interpret("dogs")).willReturn(new InterpretedQuery(
				new PetSearchCriteria(null, null, null, "dog", null, null, null, null, null), List.of()));
		mockMvc.perform(get("/search").param("q", "dogs"))
			.andExpect(status().isOk())
			.andExpect(view().name("search/searchResults"))
			.andExpect(model().attribute("criteria", hasKey("nlSearch.criteria.petType")))
			.andExpect(model().attribute("fallback", false));
		verify(ownerSearch).search(argThat(c -> "dog".equals(c.petType())), any());
	}

	@Test
	void interpreterFailureFallsBackToNameSearch() throws Exception {
		given(interpreter.interpret("Escobito")).willThrow(new QueryInterpretationException("down"));
		mockMvc.perform(get("/search").param("q", "Escobito"))
			.andExpect(status().isOk())
			.andExpect(model().attribute("fallback", true))
			.andExpect(model().attribute("results", hasSize(1)));
		verify(ownerSearch).search(eq(PetSearchCriteria.byOwnerName("Escobito")), any());
	}

	@Test
	void emptyInterpretationFallsBackToNameSearch() throws Exception {
		given(interpreter.interpret("puppies"))
			.willReturn(new InterpretedQuery(PetSearchCriteria.empty(), List.of("petType=puppy")));
		mockMvc.perform(get("/search").param("q", "puppies"))
			.andExpect(status().isOk())
			.andExpect(model().attribute("fallback", true))
			.andExpect(model().attribute("fallbackReason", "nlSearch.notUnderstood"))
			.andExpect(model().attribute("ignored", List.of("petType=puppy")))
			.andExpect(content().string(containsString("petType=puppy")));
		verify(ownerSearch).search(eq(PetSearchCriteria.byOwnerName("puppies")), any());
	}

	@Test
	void unavailableInterpreterGivesUnavailableReason() throws Exception {
		given(interpreter.interpret("dogs")).willThrow(new QueryInterpretationException("down"));
		mockMvc.perform(get("/search").param("q", "dogs"))
			.andExpect(model().attribute("fallbackReason", "nlSearch.fallback"));
	}

	@Test
	void matchedPetIsHighlighted() throws Exception {
		given(interpreter.interpret("dogs")).willReturn(new InterpretedQuery(
				new PetSearchCriteria(null, null, null, "dog", null, null, null, null, null), List.of()));
		mockMvc.perform(get("/search").param("q", "dogs"))
			.andExpect(content().string(containsString("<strong class=\"matched-pet\">Mulligan</strong>")))
			.andExpect(content().string(containsString("Rex")))
			.andExpect(content().string(not(containsString("<strong class=\"matched-pet\">Rex"))))
			.andExpect(content().string(containsString("href=\"/owners/8\"")));
	}

	@Test
	void pageBelowOneIsClamped() throws Exception {
		given(interpreter.interpret("dogs")).willReturn(new InterpretedQuery(PetSearchCriteria.empty(), List.of()));
		mockMvc.perform(get("/search").param("q", "dogs").param("page", "0")).andExpect(status().isOk());
		verify(ownerSearch).search(any(), eq(PageRequest.of(0, 5)));
	}

	static OwnerSearchResult escobito() {
		Owner owner = new Owner();
		owner.setId(8);
		owner.setFirstName("Maria");
		owner.setLastName("Escobito");
		owner.setAddress("345 Maple St.");
		owner.setCity("Madison");
		owner.setTelephone("6085557683");
		Pet mulligan = pet(10, "Mulligan", "dog");
		Pet rex = pet(14, "Rex", "cat");
		owner.addPet(mulligan);
		owner.addPet(rex);
		return new OwnerSearchResult(owner, List.of(mulligan));
	}

	private static Pet pet(int id, String name, String type) {
		PetType petType = new PetType();
		petType.setName(type);
		Pet pet = new Pet();
		pet.setId(id);
		pet.setName(name);
		pet.setType(petType);
		return pet;
	}

}
