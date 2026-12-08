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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.Test;
import org.springframework.samples.petclinic.owner.PetType;
import org.springframework.samples.petclinic.owner.PetTypeRepository;
import org.springframework.samples.petclinic.search.InterpretedQuery;
import org.springframework.samples.petclinic.search.QueryInterpretationException;

/**
 * Tests for {@link ClaudeQueryInterpreter} that need no network.
 */
class ClaudeQueryInterpreterTests {

	private static final List<String> PET_TYPES = List.of("cat", "dog", "lizard", "snake", "bird", "hamster");

	private final AnthropicClient client = mock(AnthropicClient.class);

	private final PetTypeRepository petTypes = mock(PetTypeRepository.class);

	private final ClaudeQueryInterpreter interpreter = new ClaudeQueryInterpreter(client, AiProperties.defaults(),
			petTypes, Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC));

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

	@Test
	void filtersFromTheResponseAreNormalized() throws Exception {
		respondWith("end_turn",
				textBlock("{\\\"ownerName\\\":\\\"\\\",\\\"ownerCity\\\":\\\"Madison\\\",\\\"petName\\\":\\\"\\\","
						+ "\\\"petType\\\":\\\"Dog\\\",\\\"bornFrom\\\":\\\"\\\",\\\"bornTo\\\":\\\"\\\",\\\"visitedFrom\\\":\\\"\\\","
						+ "\\\"visitedTo\\\":\\\"\\\",\\\"visitKeyword\\\":\\\"\\\"}"));
		PetType dog = new PetType();
		dog.setName("dog");
		when(petTypes.findPetTypes()).thenReturn(List.of(dog));
		InterpretedQuery result = interpreter.interpret("dogs in Madison");
		assertThat(result.criteria().petType()).isEqualTo("dog");
		assertThat(result.criteria().ownerCity()).isEqualTo("Madison");
	}

	@Test
	void refusalBecomesInterpretationException() throws Exception {
		respondWith("refusal", textBlock(""));
		assertThatThrownBy(() -> interpreter.interpret("dogs")).isInstanceOf(QueryInterpretationException.class);
	}

	@Test
	void maxTokensBecomesInterpretationException() throws Exception {
		respondWith("max_tokens", textBlock("{"));
		assertThatThrownBy(() -> interpreter.interpret("dogs")).isInstanceOf(QueryInterpretationException.class);
	}

	@Test
	void responseWithoutTextBecomesInterpretationException() throws Exception {
		respondWith("end_turn", "{\"type\":\"thinking\",\"thinking\":\"\",\"signature\":\"sig\"}");
		assertThatThrownBy(() -> interpreter.interpret("dogs")).isInstanceOf(QueryInterpretationException.class);
	}

	@Test
	void sameQueryOnTheSameDayCallsClaudeOnce() throws Exception {
		MessageService messages = respondWith("end_turn", textBlock(EMPTY_FILTERS));
		interpreter.interpret("dogs");
		interpreter.interpret("dogs");
		interpreter.interpret("cats");
		verify(messages, times(2)).create(any(StructuredMessageCreateParams.class));
	}

	@Test
	void failuresAreNotCached() throws Exception {
		MessageService messages = respondWith("refusal", textBlock(""));
		assertThatThrownBy(() -> interpreter.interpret("dogs")).isInstanceOf(QueryInterpretationException.class);
		assertThatThrownBy(() -> interpreter.interpret("dogs")).isInstanceOf(QueryInterpretationException.class);
		verify(messages, times(2)).create(any(StructuredMessageCreateParams.class));
	}

	private static final String EMPTY_FILTERS = "{\\\"ownerName\\\":\\\"\\\",\\\"ownerCity\\\":\\\"\\\",\\\"petName\\\":\\\"\\\","
			+ "\\\"petType\\\":\\\"\\\",\\\"bornFrom\\\":\\\"\\\",\\\"bornTo\\\":\\\"\\\",\\\"visitedFrom\\\":\\\"\\\","
			+ "\\\"visitedTo\\\":\\\"\\\",\\\"visitKeyword\\\":\\\"\\\"}";

	private static String textBlock(String escapedJsonText) {
		return "{\"type\":\"text\",\"text\":\"" + escapedJsonText + "\"}";
	}

	/**
	 * Stubs the client to return an API response with the given stop reason and one
	 * content block, parsed by the SDK's own JSON mapper.
	 */
	private MessageService respondWith(String stopReason, String contentBlockJson) throws Exception {
		String json = """
				{"id":"msg_test","type":"message","role":"assistant","model":"claude-opus-5-5",
				 "content":[%s],"stop_reason":"%s","stop_sequence":null,
				 "usage":{"input_tokens":10,"output_tokens":5}}""".formatted(contentBlockJson, stopReason);
		Message message = ObjectMappers.jsonMapper().readValue(json, Message.class);
		MessageService messages = mock(MessageService.class);
		when(client.messages()).thenReturn(messages);
		when(messages.create(any(StructuredMessageCreateParams.class)))
			.thenReturn(new StructuredMessage<>(ExtractedFilters.class, message));
		return messages;
	}

	private MessageCreateParams params(String query) {
		return interpreter.buildParams(query, PET_TYPES).rawParams();
	}

}
