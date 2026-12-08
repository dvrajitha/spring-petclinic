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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.samples.petclinic.owner.PetType;
import org.springframework.samples.petclinic.owner.PetTypeRepository;
import org.springframework.samples.petclinic.search.PetSearchCriteria;

/**
 * Calls the real Claude API with example requests and checks the filters it produces. A
 * small eval set: it runs only when {@code ANTHROPIC_API_KEY} is set, and costs a few
 * cents per run.
 */
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class ClaudeQueryInterpreterLiveTests {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

	private static ClaudeQueryInterpreter interpreter() {
		PetTypeRepository petTypes = mock(PetTypeRepository.class);
		when(petTypes.findPetTypes()).thenReturn(Stream.of("bird", "cat", "dog", "hamster", "lizard", "snake")
			.map(ClaudeQueryInterpreterLiveTests::petType)
			.toList());
		return new ClaudeQueryInterpreter(AnthropicOkHttpClient.fromEnv(), AiProperties.defaults(), petTypes,
				Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC));
	}

	static Stream<Arguments> examples() {
		return Stream.of(example("dogs in Madison", c -> {
			assertThat(c.petType()).isEqualTo("dog");
			assertThat(c.ownerCity()).isEqualToIgnoringCase("Madison");
		}), example("cats that had a rabies shot", c -> {
			assertThat(c.petType()).isEqualTo("cat");
			assertThat(c.visitKeyword()).containsIgnoringCase("rabies");
		}), example("pets of George Franklin", c -> {
			assertThat(c.ownerName()).isIn("Franklin", "George");
			assertThat(c.petName()).isNull();
		}), example("pets born before 2009",
				c -> assertThat(c.bornTo()).isIn(LocalDate.of(2008, 12, 31), LocalDate.of(2009, 1, 1))),
				example("visits in the last 30 days",
						c -> assertThat(c.visitedFrom()).isBetween(TODAY.minusDays(31), TODAY.minusDays(29))),
				example("what's the weather today?", c -> assertThat(c.isEmpty()).isTrue()));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("examples")
	void interpretsExample(String query, Consumer<PetSearchCriteria> expectation) {
		expectation.accept(interpreter().interpret(query).criteria());
	}

	private static Arguments example(String query, Consumer<PetSearchCriteria> expectation) {
		return Arguments.of(query, expectation);
	}

	private static PetType petType(String name) {
		PetType type = new PetType();
		type.setName(name);
		return type;
	}

}
