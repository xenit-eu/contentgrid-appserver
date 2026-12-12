# Permission-aware HAL-FORMS Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Advertise only the item mutation forms that OPA policy permits for each returned document.

**Architecture:** The appserver bundles a Rego adapter that compiles the original request decision and labeled, optional form decisions together. jOOQ projects row-level decisions in existing reads, and REST gates the forms and validates the resulting representation. Scribe generates the capability rules from the same entity/route permissions as the mutation policy and pins the corresponding appserver release.

**Tech Stack:** Java 21, Spring Security/MVC/HATEOAS, Thunx 0.18.0, OPA/Rego v1, jOOQ/PostgreSQL, Gradle and JUnit/Testcontainers.

**Spec:** [2026-12-12-permission-aware-hal-forms-design.md](../specs/2026-12-12-permission-aware-hal-forms-design.md)

## Global Constraints

- One OPA compile per request; no additional SQL statements just to evaluate permissions. The existing optional pagination count is unchanged.
- Keep item data, links, plain HAL, non-sidecar behavior, and profile create/search/HEAD templates unchanged. Mutations still authorize the actual request.
- No OPA, Thunx or opa-java-client upstream edits in this plan. Keep existing sidecar `opa.query=data.contentgrid.appserver.allow == true` and `input` intact. Only `input.entity` is unknown in the batch.
- Validate real OPA 1.15.2 (appserver integration test), 1.22.0 (runtime-platform deployment), and 1.23.0 (appserver Compose). Use `DSL.name(...)`, not plain SQL reference strings.
- Use appserver and Scribe worktrees; do not touch `jwtui` or Scribe's `.grafana-cloud`. Base Scribe on a current `origin/main` worktree, not its behind local main. Stage paths explicitly. No upstream or release work without operator authorization.

## Review Focus

- A capability named `request` must never be treated as request authorization; a legacy policy must still deny and permit requests normally (Tasks 1 and 2).
- OPA residual branches can contain `negated`, `with`, unknown labels, or support-rule references; do not silently flatten these into grants (Tasks 1 and 3).
- PostgreSQL NULL, an ID-dependent rule, and more than one printable relation path must remain independent per row; alias collisions must not turn a stored attribute into a permission (Tasks 3 and 4).
- Wildcard/mixed Accept headers, 304s after policy changes, and writes reusing the self-link or HTTP ETag must not apply the wrong validator (Tasks 4 and 5).
- A page full of items and a create with non-owning relations must not trigger extra policy requests or permission-only SQL statements (Tasks 3 and 6).

---

Use these path prefixes relative to the appserver repository (append `.java` where omitted):

| Prefix | Directory |
| --- | --- |
| ACT | `contentgrid-appserver-actuators/src/main/java/com/contentgrid/appserver/actuator/policy` |
| SEC | `contentgrid-appserver-security/src/main/java/com/contentgrid/appserver/security/opa/authorization` |
| AUTO | `contentgrid-appserver-autoconfigure/src/main/java/com/contentgrid/appserver/autoconfigure` |
| DOM | `contentgrid-appserver-domain/src/main/java/com/contentgrid/appserver/domain` |
| QE | `contentgrid-appserver-query-engine-api/src/main/java/com/contentgrid/appserver/query/engine/api` |
| JQ | `contentgrid-appserver-query-engine-impl-jooq/src/main/java/com/contentgrid/appserver/query/engine/jooq` |
| REST | `contentgrid-appserver-rest/src/main/java/com/contentgrid/appserver/rest` |
| IT | `contentgrid-appserver-integration-test/src/test/java/com/contentgrid/appserver/integration/test` |

Tests in unit-test modules mirror their main package paths under `src/test/java`.

### Task 1: Versioned capability wire contract and safe decoding

**Files:** ACT `OpaBundleBuilder`, `PolicyBundleActuator` if needed; new `contentgrid-appserver-actuators/src/main/resources/rego/hal-form-decisions.rego`; SEC `OpaBatchDecisionDecoder`; test `OpaBundleBuilderTest`, `OpaBatchDecisionDecoderTest`, and `IT/opa/PolicyBundleEndpointTest`.

**Interfaces:** Generated policies optionally expose `data.contentgrid.appserver.hal_form_permissions` as a set of strings: `item:update`, `item:delete`, `relation:add:<path>`, `relation:set:<path>`, `relation:clear:<path>`. Paths are the literal configured source-endpoint segments, not link titles or request parameters. The bundle adds `data.contentgrid.appserver.hal_form_batch.v1[decision]`. The wire label for actual authorization is the string `"request"`, guarded only by `data.contentgrid.appserver.allow == true`. Every generated/custom capability is wrapped as the **array** `["form", action]`, so even a capability named `request` cannot collide. `OpaBatchDecisionDecoder.decode(com.fasterxml.jackson.databind.JsonNode compileResponse) -> BatchDecision(PolicyDecision request, Map<String, ThunkExpression<Boolean>> templates)`.

- [ ] **Red:** Assert that the sidecar tar contains the adapter as a separate `.rego` under the same bundle root; existing `policy.rego` is unchanged. For decoder fixtures, assert `decode(actualLte500_plusUpdateLt100_plusStaticAdd).request().hasPredicate()`, `templates().keySet()` contains only update and add, and add resolves to `true`. A branch `["form", "request"]` does not permit an actual request. A `negated` or `with` term on a recognized candidate invalidates that candidate; an unusable actual branch errors rather than granting. No actual branch is a deny, including with an unconditionally allowed form. An OPA `support` module does not invalidate independent branches that don't reference it.
- [ ] **Run red:** `./gradlew :contentgrid-appserver-actuators:test --tests '*OpaBundleBuilderTest' :contentgrid-appserver-security:test --tests '*OpaBatchDecisionDecoderTest'` — new archive assertion/decoder tests fail or the new decoder is missing.
- [ ] **Implement:** Add the adapter only to the OPA bundle, not the legacy policy actuator. Match compiler bindings for the output `decision` variable and group branches independently; strip just the positive label equality. Inspect raw JSON for unsupported metadata before handing supported residuals to `QuerySetToThunkExpressionConverter` and `ThunkReducerVisitor`. The pinned client's typed `Expression` does not retain `with`/`negated`; do not deserialize to it first. Allow-list known action labels and the `input.entity` row reference shape; don't treat arbitrary `data` references as constants. Keep labels and diagnostic details out of user-visible errors.
- [ ] **Run green:** Re-run the red command plus `./gradlew :contentgrid-appserver-integration-test:test --tests '*PolicyBundleEndpointTest'` — no failed tests. Check a policy with no `hal_form_permissions` compiles an actual decision (covered end-to-end in Task 6).
- [ ] **Commit:** `feat(opa): bundle and decode labeled HAL form decisions` (adapter, decoder and tests only).

### Task 2: One compile in the existing security path

**Files:** SEC new `AppserverOpaBatchCompileClient`, `AppserverOpaPolicyDecisionPointClient`; AUTO `opa/OpaInputProviderAutoConfiguration`, relevant auto-configuration imports or ordering; DOM `authorization/AuthorizationContext`; REST `AuthorizationContextArgumentResolver`; tests `AppserverOpaPolicyDecisionPointClientTest`, `PermissionsPropagationTest`, and OPA auto-configuration context tests.

**Interfaces:** `AppserverOpaBatchCompileClient.compile(Map<String,Object> input) -> CompletableFuture<BatchDecision>` (one POST using Task 1); reuse `PolicyDecisionPointClient<Authentication,HttpServletRequest>.conditional(...)` so Thunx remains responsible for authorization and context clearing. Server-owned request attribute carrying `Map<String, ThunkExpression<Boolean>>`, not thread-local state or a header. `AuthorizationContext` adds `boolean restrictTemplates` and `Map<String, ThunkExpression<Boolean>> templatePredicates`; existing two-argument construction and `allowAll` remain unrestricted.

- [ ] **Red:** `verify(batchCompile, times(1)).compile(expectedUnchangedInput)` and `verifyNoInteractions(standardClient)` for HAL-FORMS item GET, collection GET and create POST with standard query. For a profile, relation resource, normal mutation, plain HAL-only Accept, or nonstandard query, assert one standard authorization and no batch compile. Test a wildcard that can negotiate HAL-FORMS, an explicit `q=0`, missing batch data with sidecar mode on, and sequential requests with different JWTs (no permission leakage).
- [ ] **Run red:** `./gradlew :contentgrid-appserver-security:test --tests '*AppserverOpaPolicyDecisionPointClientTest' :contentgrid-appserver-rest:test --tests '*PermissionsPropagationTest'` — new batch tests fail.
- [ ] **Implement:** Use `RequestModel`'s normalized path; gate by GET/HEAD at one or two entity path segments, or POST at one, a configured entity, and Accept negotiation not ruling out HAL-FORMS. Clearly ineligible or unknown routes use the standard PDP, not a proactive second compile. Use the existing input and query providers and the existing `OpenPolicyAgentPDPClient` for fallback. The batch transport can use the library's `OpaHttpClient.post(..., JsonNode.class)` against the configured sidecar, with the established timeout and without logging auth inputs; keep the standard client for all other requests. Register before `WebMvcAbacAutoConfiguration`'s missing-bean check. In OPA mode, empty/missing request attributes mean restricted with no permissions, not `allowAll` for forms. Don't change JWT/header authorization or the actual request authorization result.
- [ ] **Run green:** Re-run red command, then `./gradlew :contentgrid-appserver-autoconfigure:test` — no failures.
- [ ] **Commit:** `feat(security): compile request and form decisions together`.

### Task 3: Carry row-level permission results through PostgreSQL and the domain

**Files:** QE `QueryEngine`, `data/EntityData`; JQ `JOOQQueryEngine`, `TransactionalQueryEngine`, new `TemplatePermissionProjection`; DOM `DatamodelApiImpl`, `InternalEntityInstance`, `data/EntityInstance`; tests `JOOQQueryEngineTest`, `DatamodelApiImplTest`.

**Interfaces:** Add overloads of `findById`, `findAll`, and `create` that take `Map<String, ThunkExpression<Boolean>> templatePredicates` as a final argument and return the same existing types. Keep original overloads; default new overloads delegate without projecting if a query engine lacks support. `EntityData` and `EntityInstance` expose `getAllowedTemplateActions(): Set<String>` (empty by default). These are metadata, not domain attributes or event inputs.

- [ ] **Red:** Fetch two rows with different projected allowances: residual `<100`, a row-ID match, scalar true/false, SQL NULL, and two labels sharing a predicate. `assertThat(first.getAllowedTemplateActions()).containsExactlyInAnyOrder("item:update", "relation:add:members")`; the second may delete but not update. Check neither `_allow_read` nor projected aliases become attributes, including a model column whose name looks like an alias. An unreadable row must still throw; a missing row stays empty. In a Postgres create test, authorize a form based on a non-owning relation after linking it. Count jOOQ executions using an `ExecuteListener`: one SELECT for item/page fetch and the same statement count as the matching legacy create. A count query must not contain projection conditions.
- [ ] **Run red:** `./gradlew :contentgrid-appserver-query-engine-impl-jooq:test --tests '*JOOQQueryEngineTest' :contentgrid-appserver-domain:test --tests '*DatamodelApiImplTest'` — projection assertions fail or overloads are missing.
- [ ] **Implement:** Use one typed select field per distinct nonconstant predicate with `DSL.field(condition)`; keep constant true labels separately and require `Boolean.TRUE` for projected permissions. Read projection fields separately by field/ordinal so attribute decoding is unaffected. Unsupported candidate translation omits its labels; do not catch real database/network failures as policy denies. For a capability comparing the UUID primary key to a string literal, translate a canonical UUID string to a typed UUID literal for exact SQL equality. Do not normalize noncanonical strings or change ordinary query or mutation comparisons. In create, attach projection results from the existing permission read after all relations are set, without replacing the create response's existing data mapping or moving event dispatch. Transactional wrapper must forward the overload, preserving transaction scopes/retries. `DatamodelApiImpl` consumes the request's map only for `findAll`, `findById`, and `create`; keep the existing request predicate and pagination count untouched. Fast-path empty maps through original calls.
- [ ] **Run green:** Re-run red command; compare representative `EXPLAIN` plans with and without a relation predicate. Confirm filtering and paginated fetch don't evaluate template permissions in the count.
- [ ] **Commit:** `feat(query): project template permissions with document reads`.

### Task 4: Filter item and relation forms without touching links

**Files:** REST `entity/EntityRestController`, `entity/assembler/EntityDataRepresentationModelAssembler`, `hal/forms/HalFormsTemplateGenerator`; new `entity/assembler/ItemTemplateActions`; tests `entity/EntityRestControllerTest`, new `entity/assembler/EntityDataRepresentationModelAssemblerTest`, `hal/forms/HalFormsTemplateGeneratorTest`.

**Interfaces:** `ItemTemplateActions` owns the Task 1 wire labels on the REST side; takes source relation path segments. Add `restrictTemplates` to assembler context, keeping existing helpers/defaults unrestricted for non-sidecar callers. Use `AuthorizationContext.restrictTemplates()` and row `getAllowedTemplateActions()`.

- [ ] **Red:** Given `item:update` and `relation:add:members` but no clear/delete, assert templates contain only `default` and `add-members`; self and members links are unchanged. Give a second embedded row `item:delete` and assert it exposes only `delete`. Test path versus link name (`team-members` vs `members`), a required relation, and empty restricted permissions versus unrestricted context.
- [ ] **Run red:** `./gradlew :contentgrid-appserver-rest:test --tests '*EntityDataRepresentationModelAssemblerTest' --tests '*EntityRestControllerTest'` — denied forms still appear.
- [ ] **Implement:** Before constructing each template, require its typed action label in restricted mode. Keep the existing required-relation and model-presence conditions; each add/set/clear decision is independent. Thread the context into list/detail/create only; don't call OPA or SQL from rendering. Use effective HAL-FORMS negotiation to pass template projections into the domain only for applicable responses; share the same selection with Task 5 and cover concrete, wildcard and weighted Accept cases.
- [ ] **Run green:** Re-run red command, then `./gradlew :contentgrid-appserver-integration-test:test --tests '*ContentGridHalFormsConfigurationTest' --tests '*HalFormsProfileControllerTest'` — existing plain-HAL/profile expectations remain true.
- [ ] **Commit:** `feat(rest): filter HAL-FORMS document actions per row`.

### Task 5: Keep form validators and write versions compatible

**Files:** REST `VersionConstraintArgumentResolver`, `VersionValidator`, new `hal/forms/HalFormsEntityTag`, `entity/EntityRestController`; tests `VersionConstraintArgumentResolverTest`, `entity/EntityRestControllerTest`.

**Interfaces:** `HalFormsEntityTag.create(String rawVersion, Set<String> visibleTemplateKeys) -> ETag`; format `cg-hf1.<base64url version, no padding>.<base64url SHA-256 of sorted length-framed UTF-8 keys>`; `HalFormsEntityTag.versionFromTag(String unquotedTag) -> Optional<String>`. The self-link tag remains the existing version; the HTTP variant is for sidecar HAL-FORMS GET/HEAD.

- [ ] **Red:** For the same `Version`, `If-None-Match: <update-only tag>` with a changed set returns 200 and a different tag; with unchanged keys it returns 304. Test weak conditional GET comparison, wildcard, malformed variant, and `If-Match` on writes with both the raw and variant tags (stale versions return 412). Sidecar collection and item forms have `Cache-Control: private`; plain HAL and non-sidecar still emit the original tags.
- [ ] **Run red:** `./gradlew :contentgrid-appserver-rest:test --tests '*VersionConstraintArgumentResolverTest' --tests '*EntityRestControllerTest'` — current old-tag GET incorrectly returns 304 or a variant tag isn't a valid write version.
- [ ] **Implement:** Use the same negotiation result as Task 4. Compare retrieval `If-None-Match` to the representation tag, weakly, without folding it into a row `VersionConstraint`. Keep strong `If-Match` based on the extracted row version for writes and preserve wildcard semantics; do not let Spring's raw version `checkNotModified` short-circuit the new response. Derive the tag from already-rendered template keys, never by a second authorization/read. Mark private for all permission-dependent responses including 304s, with `Vary: Accept` for negotiation. Unversioned entities remain unversioned.
- [ ] **Run green:** Re-run red command — no failures, including previously existing version tests.
- [ ] **Commit:** `fix(rest): vary item HAL-FORMS validators with visible actions`.

### Task 6: Verify the full appserver path and performance

**Files:** `IT/opa/OpaResidualAuthorizationTest`, new `IT/opa/OpaHalFormsPermissionsTest` if isolating contexts; `contentgrid-appserver-integration-test/src/test/resources/rego/policy.rego`; `contentgrid-appserver-app/src/testFixtures/resources/rego/policy.rego`.

**Interfaces:** Exercise Tasks 1–5 via real OPA compile, policy bundles, MockMvc and PostgreSQL. Use the named batch client as a spy or a counting compile proxy; reset counters after seeding. A jOOQ listener is sufficient for SQL counts.

- [ ] **Test:** Assert item/list/create form keys by row, including a capability restricted by actual row ID and one relation where clear is denied but update is allowed. Check a tenant header guard, malformed/unknown optional decision, legacy bundle without capabilities, an unreadable versus missing row, and a denied mutation even after advertising a form. For a page size of 1 versus a full page, assert exactly one `/v1/compile` in either case and no additional SQL versus plain HAL except the existing size-dependent count. Test the create form against finalized relations with the same SQL count as legacy mode. For an unchanged row, change permissions across callers and assert a fresh representation instead of a stale 304.
- [ ] **Run:** `./gradlew :contentgrid-appserver-integration-test:test --tests '*Opa*' --tests '*PolicyBundleEndpointTest'` — no failures. Parameterize or select the OPA image using a test property; re-run the relevant OPA tests with `1.15.2-static`, `1.22.0`, and `1.23.0-debug`, and record actual compile/SQL counts. If a necessary regression is red, return to its owning task rather than adjusting the expected contract.
- [ ] **Commit:** `test(opa): verify permission-aware forms with real sidecars`. Run the appserver affected-module suite before release handoff.

### Task 7: Generate capabilities and roll out with the matching Scribe image pin

**Files (Scribe):** `scribe-generator/src/main/java/com/contentgrid/scribe/generator/opa/RestResourcePermissionModel.java`, `OpaPolicyProjectGenerationConfiguration.java`, new `generator/HalFormPermissionsRegoRuleGenerator.java` and `rego/RegoRuleHeadContains.java` under the same package root; matching test paths and `OpaPolicyIntegrationTest`; `scribe-generator/build.gradle`; `scribe-configurations/scribe-app/src/test/java/com/contentgrid/scribe/app/ScribeApplicationTest.java`.

**Interfaces:** Generate Task 1's `hal_form_permissions contains <label>` rules. Expose explicit form-capability metadata on relevant endpoint definitions in `RestResourcePermissionModel`, keeping shape/model authority there. The rule body narrows by `input.request.path[0]` for the owning entity and reuses `OpaNamingStrategy.allowEntityOperationRef(entityName, verb)`. No raw version constant in the controller: `ScribeRestController` reads `Application.APP_SERVER_VERSION` from the application-model artifact manifest.

- [ ] **Red:** Render an entity with a hidden relation, a to-one and a to-many relation. Assert `item:update` and published relation forms use the update guard, `item:delete` uses the delete guard, and foreign entity paths and hidden/non-form endpoints grant nothing. Check distinct published `relation:set:<path>`, `relation:add:<path>`, `relation:clear:<path>` keys. With real OPA, assert existing request authorization for these endpoints is unchanged before/after generating the capability set. Extend blueprint generation test to verify policy entrypoint and `ContentGrid-Appserver-Image` identify the paired artifact/version.
- [ ] **Run red:** `./gradlew :scribe-generator:test --tests '*HalFormPermissionsRegoRuleGeneratorTest' --tests '*OpaPolicyIntegrationTest'` from the Scribe worktree — missing rules fail.
- [ ] **Implement:** Add the v1 Rego set-head renderer if needed, emit capabilities from the shared endpoint and entity permission model, and register it alongside `RestResourcesRegoRuleGenerator`. Keep static profile policy and `allow` clauses stable. Generated `hal_form_permissions` is additive and can live in centralized policies, but only the sidecar appserver consumes it. When a matching appserver release artifact exists, pin the same published version for application-model, application-model-json and application-model-openapi in `scribe-generator/build.gradle` so generation and the appserver image header ship together. Do not guess or publish a version; if the artifact isn't available, report the final pin as release-blocked and verify against the tracked appserver branch/artifact locally if available.
- [ ] **Run green:** `./gradlew :scribe-generator:test :scribe-configurations:scribe-app:test`. Run one generated-blueprint smoke against the new appserver: request an eligible row as two principals, assert the capability set follows each, and confirm the image header pins that appserver release.
- [ ] **Commit:** `feat(scribe): generate HAL form capabilities with matching appserver version`. Report any release-blocked dependency pin separately.
