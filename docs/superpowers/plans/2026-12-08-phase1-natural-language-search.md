# Phase 1: Natural Language Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A `/search?q=` page where staff type a plain-English question and see matching owners, with the pets that matched highlighted. The LLM only translates the question into a typed criteria object.

**Architecture:** `PetSearchCriteria` (record) → `OwnerSearchRepository` (JPA Criteria API). One query returns a page of owners, with all pet and visit conditions in an `EXISTS` subquery. A second query returns the matched pet ids for the owners on that page. The result is `Page<OwnerSearchResult>`. No entity changes. A `QueryInterpreter` interface turns text into criteria; `ClaudeQueryInterpreter` implements it with structured outputs. `SearchController` falls back to an owner-name search whenever AI is off or fails.

**Tech Stack:** Java 17, Spring Boot 4.2, Spring Data JPA, Thymeleaf, Anthropic Java SDK `com.anthropic:anthropic-java:3.3.0`, JUnit 5, Mockito, H2.

**Spec:** `docs/superpowers/specs/2026-12-08-ai-search-and-assistant-design.md`

## Global Constraints

- Base package `org.springframework.samples.petclinic`; new packages `search` and `ai`.
- Java 17 source level (records and switch expressions are fine; no newer features).
- Code style: tabs, Spring Java Format. Run `./mvnw spring-javaformat:apply` before every commit. Copy the Apache license header from an existing file into every new `.java` file.
- No `http://` URLs in any file (nohttp checkstyle).
- Every new UI string is a message key added to **all 11** files in `src/main/resources/messages/` (English text in non-English files). No literal text in templates (`I18nPropertiesSyncTest`).
- Properties (in `application.properties`): `petclinic.ai.enabled=false`, `petclinic.ai.model=claude-opus-5-5`, `petclinic.ai.search-effort=low`, `petclinic.ai.assistant-effort=medium`, `petclinic.ai.assistant-max-steps=10`.
- API key only from the `ANTHROPIC_API_KEY` environment variable.
- The default `./mvnw test` must pass with no API key and no network calls to Anthropic.
- Max query length: 300 characters.

## Review Focus

- A blank or whitespace-only `q` → redirect to `/owners/find`, no model call. (Task 4)
- The interpreter throws, the API is down, or the model refuses → the page still renders, using an owner-name search on the raw text, with a "smart search unavailable" notice. (Task 4)
- The model returns a pet type that does not exist ("puppy") or a date it can't express as ISO ("next week") → the value is dropped and shown as "ignored", never sent to the query. (Task 2)
- A query longer than 300 characters → validation message, no model call. (Task 4)
- An owner with several matching pets or visits appears once, with every matching pet highlighted and the non-matching pets not highlighted. The page count is correct. An owner with no pets still matches an owner-only search such as city. (Task 1)

## File Structure

| File | Responsibility |
|---|---|
| `search/PetSearchCriteria.java` | Typed filter record; no AI dependency. |
| `search/OwnerSearchResult.java` | One result: the owner and the pets that matched. |
| `search/OwnerSearchRepository.java` | Runs the criteria as the paged owners query and the matched-pets query. |
| `search/InterpretedQuery.java` | Criteria plus the values that were ignored. |
| `search/QueryInterpreter.java`, `search/QueryInterpretationException.java` | The seam between the app and any LLM. |
| `search/SearchController.java` | `GET /search`, fallback, pagination. |
| `ai/AiProperties.java`, `ai/AiConfiguration.java` | Properties, `AnthropicClient`, `Clock`, `ClaudeQueryInterpreter` beans. |
| `ai/ExtractedFilters.java` | The JSON shape the model fills (all `String`). |
| `ai/FilterNormalizer.java` | Strings → validated `InterpretedQuery`. |
| `ai/ClaudeQueryInterpreter.java` | Prompt and API call. |
| `templates/search/searchResults.html` | Search box, "interpreted as", results, pagination. |
| Modify `templates/fragments/layout.html`, `application.properties`, `pom.xml`, 11 message files. No entity or existing repository changes. |

---

### Task 1: Search criteria and owner search query

**Files:**
- Create: `src/main/java/org/springframework/samples/petclinic/search/PetSearchCriteria.java`
- Create: `src/main/java/org/springframework/samples/petclinic/search/OwnerSearchResult.java`
- Create: `src/main/java/org/springframework/samples/petclinic/search/OwnerSearchRepository.java`
- Test: `src/test/java/org/springframework/samples/petclinic/search/OwnerSearchRepositoryTests.java`

**Interfaces:**
- Produces:
  - `public record PetSearchCriteria(String ownerName, String ownerCity, String petName, String petType, LocalDate bornFrom, LocalDate bornTo, LocalDate visitedFrom, LocalDate visitedTo, String visitKeyword)`. `null` means "not specified".
    - `static PetSearchCriteria empty()`, `static PetSearchCriteria byOwnerName(String name)`
    - `boolean isEmpty()`
    - `boolean hasPetFilters()`: true when any of `petName`, `petType`, `bornFrom`, `bornTo`, `visitedFrom`, `visitedTo` or `visitKeyword` is set.
    - `Map<String, String> labelledValues()`: `LinkedHashMap` in field order, only non-null fields, key `nlSearch.criteria.<fieldName>`, dates in ISO format.
  - `public record OwnerSearchResult(Owner owner, List<Pet> matchedPets)`. `matchedPets` keeps the order of `owner.getPets()` and is empty when `!hasPetFilters()`.
    - `boolean isMatched(Pet pet)`, used by the template.
  - `@Repository public class OwnerSearchRepository`, constructor `(EntityManager em)`:
    - `@Transactional(readOnly = true) public Page<OwnerSearchResult> search(PetSearchCriteria c, Pageable pageable)`

Query 1, the owners page: `select o from Owner o`. Owner conditions are applied on `o`. When `hasPetFilters()`, add `EXISTS` (subquery: a new `Owner` root `so`, `sp = so.join("pets")`, `st = sp.join("type")`, `so = o`, plus the pet predicates). Order by `o.lastName`, `o.firstName`, `o.id`. A count query uses the same predicates with `cb.count(o)`.

Query 2, the matched pets (only when `hasPetFilters()` and the page is not empty): `select o.id, p.id from Owner o join o.pets p join p.type t where o.id in (:pageOwnerIds)`, plus the pet predicates. Build `matchedPets` by filtering each owner's `getPets()` against the returned ids.

Build the pet predicates in **one private method** `petPredicates(CriteriaBuilder cb, CommonAbstractCriteria q, From<?, Pet> pet, Join<Pet, PetType> type, PetSearchCriteria c)`. Both the query 1 subquery and query 2 use it, so "which owners match" and "which pets are highlighted" cannot drift apart.

Semantics (all string matches case-insensitive, using `cb.lower`):
- `ownerName`: starts-with on `firstName` **or** `lastName`.
- `ownerCity`: equals. `petName`: equals. `petType`: equals on the type `name`.
- `bornFrom`/`bornTo`, `visitedFrom`/`visitedTo`: inclusive bounds.
- `visitKeyword`: contains in `description`.
- All pet conditions hold for **the same pet**. Inside `petPredicates`, visit conditions are one nested `EXISTS` (a new `Pet` root joined to `visits`, correlated on the pet id), so all visit conditions hold for **the same visit** of that pet.

- [ ] **Step 1: Write the failing tests**

`@DataJpaTest` + `@AutoConfigureTestDatabase(replace = Replace.NONE)` + `@Import(OwnerSearchRepository.class)`, like `ClinicServiceTests`. Add a helper `List<String> rows(PetSearchCriteria c)` that runs `search(c, PageRequest.of(0, 50))` and returns `"<lastName>:<matched pet names comma-separated>"` in result order, for example `"Coleman:Max,Samantha"` or `"Franklin:"`. Use the H2 sample data:

```java
@Test void emptyCriteriaReturnsAllOwners()        // totalElements == 10; every matched list empty
@Test void cityIsCaseInsensitive()                // ownerCity "madison" -> [Escobito:, Franklin:, McTavish:, Schroeder:]
@Test void petTypeAndCityCombine()                // petType "dog", ownerCity "Madison" -> [Escobito:Mulligan]
@Test void ownerAppearsOnceWithAllMatchedPets()   // petType "cat" -> [Coleman:Max,Samantha, Estaban:Sly, Franklin:Leo] (Estaban's dog Lucky is not matched)
@Test void ownerNameMatchesOwnerNotPet()          // ownerName "george" -> [Franklin:]; ownerName "dav" -> [Davis:, Davis:] (Betty, then Harold)
@Test void petNameMatchesPetNotOwner()            // petName "GEORGE" -> [McTavish:George]
@Test void visitConditionsApplyToTheSameVisit()   // visitKeyword "SPAYED" + visitedFrom 2013-01-04 -> [Coleman:Samantha]; visitedFrom 2013-01-05 -> []
@Test void severalMatchingVisitsCountOnce()       // visitedFrom 2013-01-01 -> [Coleman:Max,Samantha]; totalElements == 1
@Test void birthDateBoundsAreInclusive()          // bornTo 2007-02-24 -> [Escobito:Mulligan]
@Test void pagingCountsOwners()                   // ownerCity "Madison", PageRequest.of(0, 2): totalElements == 4, totalPages == 2, rows [Escobito:, Franklin:]
@Test void ownerWithoutPetsMatchesOwnerOnlySearch() // save a new owner (city "Madison", no pets); ownerCity "Madison" -> totalElements == 5; adding petType "dog" -> totalElements == 1
@Test void labelledValuesListsOnlySetFields()     // criteria(petType "dog", visitedFrom 2013-01-01) -> {nlSearch.criteria.petType=dog, nlSearch.criteria.visitedFrom=2013-01-01}; hasPetFilters() true; byOwnerName("x").hasPetFilters() false
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./mvnw test -Dtest=OwnerSearchRepositoryTests`
Expected: compilation failure (`PetSearchCriteria` not found).

- [ ] **Step 3: Implement `PetSearchCriteria`, `OwnerSearchResult` and `OwnerSearchRepository.search`**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./mvnw test -Dtest=OwnerSearchRepositoryTests`
Expected: 12 tests PASS. Then `./mvnw test`: all existing tests still PASS.

- [ ] **Step 5: Commit**

```bash
./mvnw spring-javaformat:apply
git add src/main/java/org/springframework/samples/petclinic/search src/test/java/org/springframework/samples/petclinic/search
git commit -m "feat(search): add typed search criteria and owner search with matched pets"
```

---

### Task 2: AI configuration and filter normalization

**Files:**
- Modify: `pom.xml` (add `com.anthropic:anthropic-java:3.3.0`), `src/main/resources/application.properties` (the five `petclinic.ai.*` properties from Global Constraints)
- Create: `ai/AiProperties.java`, `ai/AiConfiguration.java`, `ai/ExtractedFilters.java`, `ai/FilterNormalizer.java`, `search/InterpretedQuery.java`, `search/QueryInterpreter.java`, `search/QueryInterpretationException.java`
- Test: `src/test/java/org/springframework/samples/petclinic/ai/FilterNormalizerTests.java`, `src/test/java/org/springframework/samples/petclinic/ai/AiConfigurationTests.java`

**Interfaces:**
- Consumes: `PetSearchCriteria` (Task 1).
- Produces:
  - `@ConfigurationProperties("petclinic.ai") public record AiProperties(boolean enabled, String model, String searchEffort, String assistantEffort, int assistantMaxSteps)`
  - `AiConfiguration` (`@Configuration`, `@EnableConfigurationProperties(AiProperties.class)`):
    - `@Bean @ConditionalOnProperty(name = "petclinic.ai.enabled", havingValue = "true") AnthropicClient anthropicClient()`, using `AnthropicOkHttpClient.fromEnv()`
    - `@Bean @ConditionalOnMissingBean Clock clock()`, using `Clock.systemDefaultZone()`
    - (Task 3 adds the interpreter bean here.)
  - `public record InterpretedQuery(PetSearchCriteria criteria, List<String> ignored)`
  - `public interface QueryInterpreter { InterpretedQuery interpret(String query); }`. It throws `QueryInterpretationException` (an unchecked exception) on refusal or an unusable answer.
  - `public record ExtractedFilters(String ownerName, String ownerCity, String petName, String petType, String bornFrom, String bornTo, String visitedFrom, String visitedTo, String visitKeyword)`. Each field carries a `@JsonPropertyDescription` (Jackson 2 annotation, `com.fasterxml.jackson.annotation`) that says "empty string if not mentioned", and the date fields say "ISO date yyyy-MM-dd".
  - `final class FilterNormalizer { static InterpretedQuery normalize(ExtractedFilters f, Collection<String> knownPetTypes) }`

Normalization rules: trim every field, blank → `null`. `petType` lower-cased and kept only if it is in `knownPetTypes` (case-insensitive), otherwise added to `ignored` as `"petType=<value>"`. Dates are parsed with `LocalDate.parse`. On a `DateTimeParseException` the date becomes `null` and is added to `ignored` as `"<field>=<value>"`. Free-text fields over 80 characters are dropped and added to `ignored`.

- [ ] **Step 1: Write the failing tests**

```java
// FilterNormalizerTests (plain JUnit), known types = List.of("cat","dog","lizard","snake","bird","hamster")
@Test void blankFieldsBecomeNull()              // all "" -> criteria.isEmpty(), ignored empty
@Test void petTypeIsMatchedCaseInsensitively()  // petType " Dog " -> criteria.petType() == "dog"
@Test void unknownPetTypeIsIgnored()            // "puppy" -> petType null, ignored == ["petType=puppy"]
@Test void validDatesAreParsed()                // visitedFrom "2013-01-01" -> LocalDate.of(2013,1,1)
@Test void invalidDateIsIgnored()               // bornTo "next week" -> null, ignored == ["bornTo=next week"]
@Test void overlongTextIsIgnored()              // visitKeyword of 81 chars -> null, ignored size 1

// AiConfigurationTests, using ApplicationContextRunner with AiConfiguration
@Test void noClientWhenDisabled()               // petclinic.ai.enabled=false -> doesNotHaveBean(AnthropicClient.class)
@Test void clockBeanIsProvided()                // hasSingleBean(Clock.class)
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./mvnw test -Dtest='FilterNormalizerTests,AiConfigurationTests'`
Expected: compilation failure.

- [ ] **Step 3: Add the dependency and properties, then implement the classes above**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./mvnw test -Dtest='FilterNormalizerTests,AiConfigurationTests'`
Expected: 8 tests PASS. Then `./mvnw test`: all PASS (the app context starts with AI disabled).

- [ ] **Step 5: Commit**

```bash
./mvnw spring-javaformat:apply
git add pom.xml src/main/resources/application.properties src/main/java/org/springframework/samples/petclinic/ai src/main/java/org/springframework/samples/petclinic/search src/test/java/org/springframework/samples/petclinic/ai
git commit -m "feat(ai): add AI configuration, query interpreter contract and filter normalization"
```

---

### Task 3: Claude query interpreter

**Files:**
- Create: `src/main/java/org/springframework/samples/petclinic/ai/ClaudeQueryInterpreter.java`
- Modify: `ai/AiConfiguration.java` (add the interpreter bean)
- Test: `src/test/java/org/springframework/samples/petclinic/ai/ClaudeQueryInterpreterTests.java`

**Interfaces:**
- Consumes: `AiProperties`, `ExtractedFilters`, `FilterNormalizer`, `QueryInterpreter`, `QueryInterpretationException` (Task 2); `PetTypeRepository.findPetTypes()`.
- Produces:
  - `class ClaudeQueryInterpreter implements QueryInterpreter`, constructor `(AnthropicClient client, AiProperties properties, PetTypeRepository petTypes, Clock clock)`
  - package-private `StructuredMessageCreateParams<ExtractedFilters> buildParams(String query, List<String> petTypeNames)`
  - In `AiConfiguration`: `@Bean @ConditionalOnProperty(name = "petclinic.ai.enabled", havingValue = "true") QueryInterpreter queryInterpreter(...)`. Use the same property condition as the client, not `@ConditionalOnBean`, which depends on registration order.

Request: model `properties.model()`, `maxTokens(2048L)`, structured output for `ExtractedFilters` with effort `OutputConfig.Effort.of(properties.searchEffort())`. Both go into one `StructuredOutputConfig` built with `StructuredOutputConfig.builder()`; check the builder's setter names with `javap` if `javac` rejects them. Omit `thinking` (adaptive is the default on Opus 5.5 and cannot be disabled). Put the user's query in the user message, unchanged.

System prompt (exact copy):

```
You translate a veterinary clinic receptionist's search request into search filters.
Today is {today}. Known pet types: {comma-separated pet types}.
Fill only the filters the request mentions; use an empty string for every other filter.
Resolve relative dates ("last 6 months", "before 2010") to ISO dates (yyyy-MM-dd) using today's date.
"Born before X" sets bornTo; "visited since X" sets visitedFrom. Bounds are inclusive.
ownerName is a first or last name of the owner, never a pet's name.
visitKeyword is one word or short phrase to find in visit descriptions, such as "rabies".
If the request is not a search for owners, pets or visits, return all filters empty.
```

`interpret(query)`: build the params, call `client.messages().create(params)`, take the first typed text block, and pass it to `FilterNormalizer.normalize` with the pet type names. Throw `QueryInterpretationException` in three cases: `stopReason` is `refusal` or `max_tokens`, there is no text block, or the SDK throws (wrap the `AnthropicException`).

- [ ] **Step 1: Write the failing tests**

Use a `Clock.fixed` at 2026-12-08 UTC, a Mockito `PetTypeRepository`, and a Mockito `AnthropicClient`. `buildParams` does not call the client.

```java
@Test void systemPromptContainsTodayAndPetTypes()  // params.rawParams().system() text contains "Today is 2026-12-08" and "cat, dog"
@Test void usesConfiguredModel()                   // params.rawParams().model().asString() == "claude-opus-5-5"
@Test void userQueryIsPassedUnchanged()            // the single user message's text == "dogs in Madison"
@Test void sdkFailureBecomesInterpretationException() // client.messages() throws AnthropicServiceException -> assertThrows(QueryInterpretationException.class, ...)
```

If `rawParams()` is not the accessor name on `StructuredMessageCreateParams`, use the one `javap` shows. The assertions stay the same.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./mvnw test -Dtest=ClaudeQueryInterpreterTests`
Expected: compilation failure.

- [ ] **Step 3: Implement `ClaudeQueryInterpreter` and register the bean**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./mvnw test -Dtest=ClaudeQueryInterpreterTests`, then `./mvnw test`
Expected: all PASS.

- [ ] **Step 5: Commit and tag**

```bash
./mvnw spring-javaformat:apply
git add src/main/java/org/springframework/samples/petclinic/ai src/test/java/org/springframework/samples/petclinic/ai
git commit -m "feat(ai): interpret natural language search with Claude structured outputs"
git tag blog-02
```

---

### Task 4: Search page with fallback

**Files:**
- Create: `src/main/java/org/springframework/samples/petclinic/search/SearchController.java`, `src/main/resources/templates/search/searchResults.html`
- Modify: `templates/fragments/layout.html` (menu item after "Find Owners": `menuItem ('/search','search','smart search','comments',#{nlSearch})`), all 11 `messages*.properties`
- Test: `src/test/java/org/springframework/samples/petclinic/search/SearchControllerTests.java`

**Interfaces:**
- Consumes: `QueryInterpreter`, `InterpretedQuery`, `PetSearchCriteria`, `OwnerSearchResult`, `OwnerSearchRepository` (Tasks 1–3).
- Produces: `GET /search?q=&page=` (page default 1, size 5). Model attributes: `q`, `results` (`List<OwnerSearchResult>`), `currentPage`, `totalPages`, `totalItems`, `criteria` (`Map<String,String>` from `labelledValues()`), `ignored` (`List<String>`), `fallback` (`boolean`).

Controller behaviour, in order:
1. If `q` is null or blank → `redirect:/owners/find`.
2. If `q.strip().length() > 300` → render the view with the `nlSearch.tooLong` error and no results. No model call.
3. Get the interpreter with `ObjectProvider<QueryInterpreter>.getIfAvailable()`. If it is absent or throws any `RuntimeException`, use `PetSearchCriteria.byOwnerName(q.strip())` with `fallback=true` (log the exception at WARN).
4. Run `ownerSearch.search(criteria, PageRequest.of(page - 1, 5))`. Clamp `page` below 1 to 1.
5. Always render `search/searchResults`, even for 0 or 1 result.

Template: a search form (`th:placeholder="#{nlSearch.placeholder}"`). Then, when not falling back, an "Interpreted as" line built from `criteria` (each label rendered with `#{${entry.key}}`) and an "ignored" line. Then the fallback notice and the no-results message. Then the owners table copied from `owners/ownersList.html`: name (linking to `/owners/{id}`), address, city, telephone, pets. In the pets column, a matched pet is wrapped in `<strong class="matched-pet">` (`result.isMatched(pet)`). When `criteria` has pet filters, a hint line `#{nlSearch.matchedHint}` appears above the table. Pagination links go to `@{/search(q=${q},page=${i})}`.

Message keys (English values; copy into all 11 files):

```
nlSearch=Smart Search
nlSearch.placeholder=e.g. dogs in Madison that had a rabies shot
nlSearch.submit=Search
nlSearch.interpretedAs=Interpreted as
nlSearch.ignored=Ignored
nlSearch.fallback=Smart search is unavailable, so this is a name search.
nlSearch.noResults=No owners match this search.
nlSearch.matchedHint=Pets that match the search are shown in bold.
nlSearch.tooLong=Please keep the search under 300 characters.
nlSearch.criteria.ownerName=owner name
nlSearch.criteria.ownerCity=city
nlSearch.criteria.petName=pet name
nlSearch.criteria.petType=pet type
nlSearch.criteria.bornFrom=born from
nlSearch.criteria.bornTo=born until
nlSearch.criteria.visitedFrom=visited from
nlSearch.criteria.visitedTo=visited until
nlSearch.criteria.visitKeyword=visit mentions
```

- [ ] **Step 1: Write the failing tests**

`@WebMvcTest(SearchController.class)` with `@MockitoBean QueryInterpreter interpreter` and `@MockitoBean OwnerSearchRepository ownerSearch`. Stub `ownerSearch.search(any(), any())` to return a one-result `PageImpl<OwnerSearchResult>`: owner Maria Escobito (id 8) with pets Mulligan (dog) and Rex (cat), and matchedPets `[Mulligan]`.

```java
@Test void blankQueryRedirectsToFindOwners()      // GET /search?q=%20 -> redirectedUrl("/owners/find"); verifyNoInteractions(interpreter)
@Test void tooLongQueryIsRejected()               // q = "a".repeat(301) -> status OK, model attribute "error" present; verifyNoInteractions(interpreter)
@Test void interpretedCriteriaAreShown()          // interpreter returns criteria(petType "dog") -> view "search/searchResults", model criteria contains key "nlSearch.criteria.petType", fallback == false; verify(ownerSearch).search(argThat(c -> "dog".equals(c.petType())), any())
@Test void interpreterFailureFallsBackToNameSearch() // interpreter throws QueryInterpretationException, q "Escobito" -> fallback == true; verify(ownerSearch).search(eq(PetSearchCriteria.byOwnerName("Escobito")), any())
@Test void matchedPetIsHighlighted()              // content contains "<strong class=\"matched-pet\">Mulligan</strong>", contains "Rex" but not "<strong class=\"matched-pet\">Rex", and href "/owners/8"
@Test void pageBelowOneIsClamped()                // page=0 -> verify(ownerSearch).search(any(), eq(PageRequest.of(0, 5)))
```

Add one more test in a separate class, `SearchControllerWithoutAiTests`, which is a `@WebMvcTest` without a `QueryInterpreter` bean: `GET /search?q=Franklin` returns `fallback == true`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./mvnw test -Dtest='SearchController*Tests'`
Expected: compilation failure.

- [ ] **Step 3: Implement the controller, the template, the nav item and the message keys**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./mvnw test`
Expected: all PASS, including `I18nPropertiesSyncTest`.

- [ ] **Step 5: Commit**

```bash
./mvnw spring-javaformat:apply
git add src/main/java/org/springframework/samples/petclinic/search src/main/resources/templates src/main/resources/messages src/test/java/org/springframework/samples/petclinic/search
git commit -m "feat(search): add smart owner search page with matched pets and name-search fallback"
```

---

### Task 5: Live checks, docs and a manual run

**Files:**
- Create: `src/test/java/org/springframework/samples/petclinic/ai/ClaudeQueryInterpreterLiveTests.java`
- Modify: `README.md` (a "Smart search (AI)" section: how to set `ANTHROPIC_API_KEY` and run with `--petclinic.ai.enabled=true`, and the cost note)

**Interfaces:**
- Consumes: `ClaudeQueryInterpreter` (Task 3).

- [ ] **Step 1: Write the live tests**

The class is annotated `@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")`. It builds `ClaudeQueryInterpreter` directly with `AnthropicOkHttpClient.fromEnv()`, the default `AiProperties` values, a mocked `PetTypeRepository` returning the six sample types, and `Clock.fixed(2026-12-08)`. It is a `@ParameterizedTest` over:

| Query | Expected |
|---|---|
| `dogs in Madison` | petType `dog`, ownerCity equalsIgnoreCase `Madison` |
| `cats that had a rabies shot` | petType `cat`, visitKeyword contains `rabies` |
| `pets of George Franklin` | ownerName is `Franklin` or `George`; petName null |
| `pets born before 2009` | bornTo is 2008-12-31 or 2009-01-01 |
| `visits in the last 30 days` | visitedFrom within ±1 day of 2026-11-08 |
| `what's the weather today?` | `criteria.isEmpty()` |

- [ ] **Step 2: Run them with a key**

Run: `ANTHROPIC_API_KEY=… ./mvnw test -Dtest=ClaudeQueryInterpreterLiveTests`
Expected: 6 PASS. Without the key, `./mvnw test` reports them as skipped.

- [ ] **Step 3: Manual run**

Run: `./mvnw spring-boot:run -Dspring-boot.run.arguments=--petclinic.ai.enabled=true`. Open `localhost:8080/search?q=dogs in Madison`.
Expected: "Interpreted as: pet type dog · city Madison", one owner, Maria Escobito, with **Mulligan** in bold. Then try `cats that had a rabies shot`. Expected: one owner, Jean Coleman, with **Max** and **Samantha** in bold. Then stop the app and run it without the flag. The same URL shows the fallback notice.

- [ ] **Step 4: Commit and tag**

```bash
./mvnw spring-javaformat:apply
git add src/test/java/org/springframework/samples/petclinic/ai README.md
git commit -m "test(ai): add live interpreter checks and document smart search"
git tag blog-03
```
