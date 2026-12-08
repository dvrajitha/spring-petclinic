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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.MessageCreateParams;
import org.junit.jupiter.api.Test;
import org.springframework.samples.petclinic.owner.PetTypeRepository;
import org.springframework.samples.petclinic.search.QueryInterpretationException;

/**
 * Tests for {@link ClaudeQueryInterpreter} that need no network.
 */
class ClaudeQueryInterpreterTests {

	private static final List<String> PET_TYPES = List.of("cat", "dog", "lizard", "snake", "bird", "hamster");

	private final AnthropicClient client = mock(AnthropicClient.class);

	private final ClaudeQueryInterpreter interpreter = new ClaudeQueryInterpreter(client, AiProperties.defaults(),
			mock(PetTypeRepository.class), Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC));

	@Test
	void systemPromptContainsTodayAndPetTypes() {
		String system = params("dogs in Madison").system().orElseThrow().asString();
		assertThat(system).contains("Today is 2026-12-08").contains("cat, dog");
	}

	@Test
	void usesConfiguredModel() {
		assertThat(params("dogs in Madison").model().asString()).isEqualTo("claude-opus-5-5");
	}

	@Test
	void userQueryIsPassedUnchanged() {
		MessageCreateParams params = params("dogs in Madison");
		assertThat(params.messages()).hasSize(1);
		assertThat(params.messages().get(0).content().asString()).isEqualTo("dogs in Madison");
	}

	@Test
	void sdkFailureBecomesInterpretationException() {
		when(client.messages()).thenThrow(new AnthropicException("connection refused"));
		assertThatThrownBy(() -> interpreter.interpret("dogs in Madison"))
			.isInstanceOf(QueryInterpretationException.class)
			.hasCauseInstanceOf(AnthropicException.class);
	}

	private MessageCreateParams params(String query) {
		return interpreter.buildParams(query, PET_TYPES).rawParams();
	}

}
