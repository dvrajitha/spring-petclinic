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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.aot.DisabledInAotMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Tests for {@link SearchController} when AI is switched off, so there is no
 * {@link QueryInterpreter} bean.
 */
@WebMvcTest(SearchController.class)
@DisabledInNativeImage
@DisabledInAotMode
class SearchControllerWithoutAiTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OwnerSearchRepository ownerSearch;

	@Test
	void searchFallsBackToNameSearch() throws Exception {
		given(ownerSearch.search(any(), any())).willAnswer(
				invocation -> new PageImpl<>(List.of(SearchControllerTests.escobito()), invocation.getArgument(1), 1));
		mockMvc.perform(get("/search").param("q", "Franklin"))
			.andExpect(status().isOk())
			.andExpect(model().attribute("fallback", true));
		verify(ownerSearch).search(eq(PetSearchCriteria.byOwnerName("Franklin")), any());
	}

}
