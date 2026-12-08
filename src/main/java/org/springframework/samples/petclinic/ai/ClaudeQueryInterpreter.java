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

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.StructuredTextBlock;

import org.springframework.samples.petclinic.owner.PetType;
import org.springframework.samples.petclinic.owner.PetTypeRepository;
import org.springframework.samples.petclinic.search.InterpretedQuery;
import org.springframework.samples.petclinic.search.QueryInterpretationException;
import org.springframework.samples.petclinic.search.QueryInterpreter;

/**
 * Interprets a search request with one Claude call. Structured outputs constrain the
 * answer to the {@link ExtractedFilters} schema, so the model can only fill in filters:
 * it never writes SQL or touches the database.
 */
public class ClaudeQueryInterpreter implements QueryInterpreter {

	private static final long MAX_TOKENS = 4096L;

	private static final int CACHE_SIZE = 200;

	private static final String SYSTEM_PROMPT = """
			You translate a veterinary clinic receptionist's search request into search filters.
			Today is %s. Known pet types: %s.
			Fill only the filters the request mentions; use an empty string for every other filter.
			Resolve relative dates ("last 6 months", "before 2010") to ISO dates (yyyy-MM-dd) using today's date.
			"Born before X" sets bornTo; "visited since X" sets visitedFrom. Bounds are inclusive.
			ownerName is a first or last name of the owner, never a pet's name.
			visitKeyword is one word or short phrase to find in visit descriptions, such as "rabies".
			If the request is not a search for owners, pets or visits, return all filters empty.""";

	private final AnthropicClient client;

	private final AiProperties properties;

	private final PetTypeRepository petTypes;

	private final Clock clock;

	/**
	 * Successful interpretations, keyed by today's date and the query. Paging through
	 * results re-sends the query; the cache keeps every page on the same filters without
	 * a new model call. The date in the key keeps relative dates ("last 30 days")
	 * correct.
	 */
	private final Map<String, InterpretedQuery> cache = new LinkedHashMap<>(16, 0.75f, true) {

		@Override
		protected boolean removeEldestEntry(Map.Entry<String, InterpretedQuery> eldest) {
			return size() > CACHE_SIZE;
		}

	};

	public ClaudeQueryInterpreter(AnthropicClient client, AiProperties properties, PetTypeRepository petTypes,
			Clock clock) {
		this.client = client;
		this.properties = properties;
		this.petTypes = petTypes;
		this.clock = clock;
	}

	@Override
	public InterpretedQuery interpret(String query) {
		String key = LocalDate.now(clock) + "|" + query;
		synchronized (cache) {
			InterpretedQuery cached = cache.get(key);
			if (cached != null) {
				return cached;
			}
		}
		InterpretedQuery result = callClaude(query);
		synchronized (cache) {
			cache.put(key, result);
		}
		return result;
	}

	private InterpretedQuery callClaude(String query) {
		List<String> petTypeNames = petTypes.findPetTypes().stream().map(PetType::getName).toList();
		ExtractedFilters filters;
		try {
			StructuredMessage<ExtractedFilters> response = client.messages().create(buildParams(query, petTypeNames));
			StopReason stopReason = response.stopReason().orElse(null);
			if (StopReason.REFUSAL.equals(stopReason) || StopReason.MAX_TOKENS.equals(stopReason)) {
				throw new QueryInterpretationException("Claude stopped with " + stopReason);
			}
			filters = response.content()
				.stream()
				.flatMap(block -> block.text().stream())
				.map(StructuredTextBlock::text)
				.findFirst()
				.orElseThrow(() -> new QueryInterpretationException("Claude returned no filters"));
		}
		catch (AnthropicException ex) {
			throw new QueryInterpretationException("Claude call failed: " + ex.getMessage(), ex);
		}
		return FilterNormalizer.normalize(filters, petTypeNames);
	}

	StructuredMessageCreateParams<ExtractedFilters> buildParams(String query, List<String> petTypeNames) {
		return MessageCreateParams.builder()
			.outputConfig(StructuredOutputConfig.<ExtractedFilters>builder()
				.format(ExtractedFilters.class)
				.effort(OutputConfig.Effort.of(properties.searchEffort()))
				.build())
			.model(properties.model())
			.maxTokens(MAX_TOKENS)
			.system(SYSTEM_PROMPT.formatted(LocalDate.now(clock), String.join(", ", petTypeNames)))
			.addUserMessage(query)
			.build();
	}

}
