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

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the AI features, bound from {@code petclinic.ai.*}. The API key is never a
 * property: the client reads {@code ANTHROPIC_API_KEY} from the environment.
 *
 * @param enabled whether the AI features are switched on
 * @param model the Claude model id
 * @param searchEffort effort level for interpreting search queries
 * @param assistantEffort effort level for the assistant's agent loop
 * @param assistantMaxSteps maximum model calls per assistant turn
 */
@ConfigurationProperties("petclinic.ai")
public record AiProperties(boolean enabled, String model, String searchEffort, String assistantEffort,
		int assistantMaxSteps) {

	public AiProperties {
		model = (model != null) ? model : "claude-opus-5-5";
		searchEffort = (searchEffort != null) ? searchEffort : "low";
		assistantEffort = (assistantEffort != null) ? assistantEffort : "medium";
		assistantMaxSteps = (assistantMaxSteps > 0) ? assistantMaxSteps : 10;
	}

	/**
	 * The default settings, with AI switched on.
	 */
	public static AiProperties defaults() {
		return new AiProperties(true, null, null, null, 0);
	}

}
