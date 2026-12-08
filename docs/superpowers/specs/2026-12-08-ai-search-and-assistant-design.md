# AI in an Existing App: Natural Language Search and a Front-Desk Assistant

**Date:** 2026-12-08
**Status:** Approved direction, plans written
**Purpose:** Show how to add AI to an existing Spring Boot application (PetClinic) in two steps: first a single LLM call as a feature, then an agent loop that operates the app through its own services.

## Goals

1. **Phase 1 – Natural language search.** Staff type a question such as "dogs in Madison that visited after 2013" and get matching owners, each with the pets that matched highlighted. It upgrades the app's existing "Find Owners" flow rather than adding a new kind of page. The LLM only translates text into a typed criteria object; the app runs the query.
2. **Phase 2 – Front-desk assistant.** Staff type a task such as "book a checkup for George Franklin's cat next Tuesday, she's sneezing". An agent loop calls the app's read tools, asks for clarification when needed, and books the visit only after the user approves.
3. Both phases are written as teaching material for a blog series (see the last section), so the code favours clarity over cleverness: a hand-written agent loop, no frameworks hiding the mechanics.

## Non-goals

- Text-to-SQL. The model never produces SQL or touches the database.
- Vector search / embeddings. Possible later for meaning-based matching on `Visit.description`.
- Linking visits to vets. The schema has no visit→vet relation; scheduling by vet is out of scope.
- Authentication, multi-user session isolation, persistence of assistant conversations. This is a demo app.
- Streaming (SSE). Phase 2 returns a full turn per request; streaming can be added later.

## Data the features work with

From `db/h2/data.sql` and the entities:

- **Owner:** firstName, lastName, address, city, telephone; has pets (`owner_id`, unidirectional `Owner → Pet`).
- **Pet:** name, birthDate, type (`PetType`: cat, dog, lizard, snake, bird, hamster); has visits.
- **Visit:** date, description (not blank, max 255). New visits must be dated after today (`VisitController`).
- **Vet:** names and specialties (read only).

PetClinic is owner-centric. "Find Owners" is the entry point, and pets and visits live under `/owners/{id}`. `Pet` has no back-reference to `Owner`. The search follows that: **results are owners**, and each result lists the owner's pets with the **matched pets highlighted**. The entities are not changed.

The search runs two queries per page:
1. **Owners page:** owner conditions are applied directly on the `Owner` root. All pet and visit conditions go into one `EXISTS` subquery (owner → pets → type, plus a nested `EXISTS` on visits). Each owner appears once, so the count and paging are plain. An owner with no pets still matches a search that has only owner conditions.
2. **Matched pets:** for the owner ids on that page, select `(owner id, pet id)` pairs that meet the same pet and visit conditions. This query uses the same predicate builder as step 1. It runs only when the criteria include a pet or visit filter.

## Architecture

```
            Phase 1                                    Phase 2
 "dogs in Madison"                         "book Leo a checkup next Tuesday"
        │                                                │
 SearchController  GET /search?q=          AssistantController  POST /assistant/...
        │                                                │
 QueryInterpreter (interface)              AssistantAgent  (manual tool loop, max 10 steps)
   └─ ClaudeQueryInterpreter                 ├─ Claude Messages API (tools, adaptive thinking)
        │  structured output                 └─ AssistantTools
        ▼                                         ├─ search_owners  ─┐
 PetSearchCriteria (record)                       ├─ get_owner        │ read: run immediately
        │                                         ├─ list_vets       ─┘
        ▼                                         └─ add_visit  ── write: pause for approval
 OwnerSearchRepository (Criteria API,                      │
   Page<OwnerSearchResult>:                                │
   owner + matched pets)  ◄───────────── reused ───────────┘  VisitBookingService
```

Package layout (new code):

| Package | Responsibility |
|---|---|
| `search` | `PetSearchCriteria`, `OwnerSearchResult`, `OwnerSearchRepository`, `QueryInterpreter`, `SearchController`. No AI dependency. |
| `ai` | `AiProperties`, `AiConfiguration` (the `AnthropicClient` bean), `ClaudeQueryInterpreter`, `ExtractedFilters`, `FilterNormalizer`. |
| `assistant` | `AssistantTools`, `AssistantAgent`, `AssistantConversations`, `AssistantController`, view records. |
| `owner` | Gains `VisitBookingService` (shared by the assistant; validation rules match `VisitController`). |

## Key decisions

| Decision | Choice | Why |
|---|---|---|
| Search result unit | Owners, each with the matched pets highlighted (`OwnerSearchResult`); no entity changes | The app is owner-centric, so this upgrades "Find Owners" and keeps its screens. Highlighting still answers pet questions such as "which cats had a rabies shot". |
| LLM SDK | Anthropic Java SDK `com.anthropic:anthropic-java:3.3.0` | Typed structured outputs from a Java record; the raw tool loop is visible for the blog. |
| Model | `claude-opus-5-5`, configurable via `petclinic.ai.model` | Default current model. `claude-haiku-5-5` is a cheaper option for Phase 1 extraction – the owner's call. |
| Effort | Phase 1 `low`, Phase 2 `medium` (configurable) | Extraction is simple; the agent needs more judgment. Opus 5.5 defaults to `medium` and cannot disable thinking. |
| On/off switch | `petclinic.ai.enabled` (default `false`) | The app and all existing tests run without an API key. With AI off, `/search` falls back to last-name search and `/assistant` shows a "not configured" message. |
| Structured output | Class-based `outputConfig(ExtractedFilters.class)`; all fields are `String`, empty string = not specified | Avoids schema edge cases with dates and optional fields; `FilterNormalizer` parses and validates in plain Java. |
| Refusals / failures | Any exception, refusal, or empty result from the interpreter → fall back to last-name search with the raw query | The page always works. Server-side refusal fallbacks (beta) are not used, because the app already has a fallback. |
| Agent loop | Hand-written loop on `client.messages()`; `tool_choice` auto (forced tool choice is rejected on Opus 5.5) | Readers see every step. History is append-only: each assistant `Message` is appended with `toParam()` unchanged, so thinking blocks are preserved. |
| Write approval | The loop stops when the model calls `add_visit`; the UI shows Approve/Reject; approval executes and resumes, rejection returns an error tool result and resumes | Human in the loop for every write. |
| Step limit | 10 model calls per user turn | Bounds cost and runaway loops. |
| Conversation state | In-memory `ConcurrentHashMap<String, Conversation>` keyed by a UUID kept in the page | Enough for a demo; noted as a production gap. |
| i18n | Every new UI string is a message key added to all 11 `messages*.properties` files (English text in non-English files) | `I18nPropertiesSyncTest` fails on literal HTML text or missing keys. |

## Configuration

```properties
petclinic.ai.enabled=false
petclinic.ai.model=claude-opus-5-5
petclinic.ai.search-effort=low
petclinic.ai.assistant-effort=medium
petclinic.ai.assistant-max-steps=10
```

The API key comes from `ANTHROPIC_API_KEY` (`AnthropicOkHttpClient.fromEnv()`), never from properties.

## Testing strategy

- **No network in the default build.** Query logic, normalization, controllers, tools and the agent loop are tested against H2 or a mocked `AnthropicClient`/`QueryInterpreter`.
- **Live checks** (`*LiveTests`) run only when `ANTHROPIC_API_KEY` is set (`@EnabledIfEnvironmentVariable`). They hold a small set of example phrasings with expected criteria – a minimal eval set that catches prompt regressions.

## Production gaps (for the final blog post, not for implementation)

Auth and per-user conversations, persistence and audit storage, PII sent to the model (owner names, phone numbers), data retention settings, rate limits and cost monitoring, prompt-injection via stored text (visit descriptions are user-entered and are fed back to the model as tool results).

## Blog series mapping

The work ships in milestones that each give one post. Each milestone ends with a git tag (`blog-01` …) so readers can check out the exact code.

| # | Working title | Milestone (plan tasks) | Builds on existing post |
|---|---|---|---|
| 1 | Adding AI to an Existing Spring Boot App: Where Does It Fit? | Design only (this document), including "follow the app's grain: PetClinic is owner-centric" | — |
| 2 | Natural Language Search with Structured Outputs (and Why Not Text-to-SQL) | Phase 1 Tasks 1–3 | "System Prompt, User Prompt and Context" |
| 3 | Shipping an LLM Feature: Fallbacks, "Interpreted As", and Testing Without the Network | Phase 1 Tasks 4–5 | — |
| 4 | From Feature to Agent: Turning Your Services into Tools | Phase 2 Tasks 1–3 | "LLMs, Tools and Harnesses" (plain-Java loop → loop inside a real app) |
| 5 | Human in the Loop: Approving an Agent's Writes | Phase 2 Tasks 4–5 | — |
| 6 | What It Would Take for Production | Production gaps section | — |

Plans:
- `docs/superpowers/plans/2026-12-08-phase1-natural-language-search.md`
- `docs/superpowers/plans/2026-12-08-phase2-front-desk-assistant.md`
