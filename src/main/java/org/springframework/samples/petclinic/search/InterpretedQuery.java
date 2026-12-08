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

/**
 * The result of interpreting a natural language query.
 *
 * @param criteria the search filters to run
 * @param ignored values the interpreter produced but could not use, as
 * {@code field=value}, so the page can say what was dropped
 */
public record InterpretedQuery(PetSearchCriteria criteria, List<String> ignored) {

	public InterpretedQuery {
		ignored = List.copyOf(ignored);
	}

}
