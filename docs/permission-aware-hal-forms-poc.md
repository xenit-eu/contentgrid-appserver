# Permission-aware HAL-FORMS: proof of concept

The POC adds **one labeled OPA compile instead of the usual single-decision compile**, then evaluates the row-dependent form permissions **as boolean columns in the existing SQL fetch**. No OPA call or extra database fetch is made per item. The result is a per-document set of form actions, not a change to which documents a caller can read or mutate.

Scope: item update/delete and relation add/set/clear on item GETs, embedded collection items, and create responses. Links, plain HAL, profile forms, and non-sidecar behavior are unchanged. A visible form is a hint about the current row; the subsequent mutation must still pass `allow` for its real method, path, headers and data.

## Policy delta: keep `allow`, add `hal_form_permissions`

Previously the policy exposed `allow`, for the request that was actually sent. For example, a GET on `/customers` can leave a residual read predicate such as `input.entity.total_spend <= 100`. That says nothing about whether the caller can PUT or DELETE a returned customer. We tried batching simulated write requests against `allow` with Rego `with input` overrides. On all three tested OPA versions those overrides left unevaluated policy calls, not expressions that the SQL translator could use.

The POC leaves `allow` intact and adds an optional Rego set of stable action strings. Scribe generates rules like these from the **same endpoint permission model and `can_*` guards** used by `allow`:

```rego
# New rules in the existing blueprint policy package; existing allow rules stay as-is.
hal_form_permissions contains "item:update" if {
    input.request.path[0] == "customers"
    can_update_customer == true
}

hal_form_permissions contains "relation:add:invoices" if {
    input.request.path[0] == "customers"
    can_update_customer == true
}

hal_form_permissions contains "item:delete" if {
    input.request.path[0] == "customers"
    can_delete_customer == true
}
```

`path[0]` selects the entity of the **incoming** request. There is deliberately no check for a hypothetical `PUT` or `DELETE` request. Policy can use the current caller, stable context such as a tenant header, and the source row. For example, the integration fixture's delete hint compares `input.entity.id` to `input.auth.principal.deletable_id`; it doesn't need a document ID before compiling a collection or create request. Scribe uses the update guard for generated relation actions, but a custom policy can grant `relation:add:invoices` without granting `relation:clear:invoices`.

| Label | Form it gates |
| --- | --- |
| `item:update` | `default` (PUT) |
| `item:delete` | `delete` (DELETE) |
| `relation:add:<path>` | `add-<link-name>` (POST, to-many) |
| `relation:set:<path>` | `set-<link-name>` (PUT, to-one) |
| `relation:clear:<path>` | `clear-<link-name>` (DELETE) |

`<path>` is the relation's configured source URL segment, not its link name. The model still decides whether a form exists at all: a hidden relation has no form, and a required relation cannot expose a clear form simply because its label is granted.

### One call to OPA

The appserver adds a small adapter module beside the blueprint's policy in the sidecar bundle. In the default package, the adapter is:

```rego
package contentgrid.appserver.hal_form_batch

import rego.v1

v1 contains "request" if {
    data.contentgrid.appserver.allow == true
}

v1 contains ["form", action] if {
    some action in data.contentgrid.appserver.hal_form_permissions
}
```

For eligible HAL-FORMS requests the appserver sends **one** `POST /v1/compile`, querying `data.contentgrid.appserver.hal_form_batch.v1[decision]` with its normal request and caller input and `unknowns: ["input.entity"]`. OPA can resolve known caller and header conditions immediately and leaves only the conditions it couldn't resolve without a row. The decoder groups the branches by label, removes the label binding, and translates each group's residual disjunction separately. A label-only branch is a constant allow; no branch means no grant. The scalar `"request"` and the wrapped `["form", action]` labels cannot collide: a template decision can never authorize the request.

An older bundle can omit `hal_form_permissions` entirely. Its `allow` still governs the request, but this appserver advertises no item mutation forms. Endpoints that cannot return an item HAL-FORMS representation, plain-HAL-only requests, and custom `opa.query` values use the ordinary authorization path. The default query is `data.contentgrid.appserver.allow == true`.

Sources: [bundle adapter](../contentgrid-appserver-actuators/src/main/resources/rego/hal-form-decisions.rego), [batch PDP client](../contentgrid-appserver-security/src/main/java/com/contentgrid/appserver/security/opa/authorization/AppserverOpaPolicyDecisionPointClient.java), [decision decoder](../contentgrid-appserver-security/src/main/java/com/contentgrid/appserver/security/opa/authorization/OpaBatchDecisionDecoder.java), and [real-sidecar policy fixture](../contentgrid-appserver-integration-test/src/test/resources/rego/policy.rego). In Scribe, see `RestResourcePermissionModel` and `HalFormPermissionsRegoRuleGenerator` in `scribe-generator/src/main/java/com/contentgrid/scribe/generator/opa/`.

### Captured compile response: creator audit metadata

This example was captured from OPA `1.23.0` with the appserver's bundle adapter and a small example policy for `GET /customers`. A user can read rows created under their issuer, but gets the update form only for rows they created themselves. The GET `allow` rule uses `can_read_customer`; the PUT `allow` rule and the form capability reuse `can_update_customer`:

```rego
can_read_customer if {
    input.auth.authenticated == true
    input.auth.principal.kind == "user"
    input.entity.audit_metadata.created_by.namespace == input.auth.principal.iss
}

can_update_customer if {
    can_read_customer
    input.entity.audit_metadata.created_by.id == input.auth.principal.sub
}

hal_form_permissions contains "item:update" if {
    input.request.path[0] == "customers"
    can_update_customer
}
```

The compile input identifies the caller as `sub: "alice"`, `iss: "https://id.example.test"`. The entire `input.entity` document is unknown. This is the actual batch response, reformatted for readability:

```json
{
  "result": {
    "queries": [
      [
        {"index": 0, "terms": [
          {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
          {"type": "string", "value": "https://id.example.test"},
          {"type": "ref", "value": [
            {"type": "var", "value": "input"}, {"type": "string", "value": "entity"},
            {"type": "string", "value": "audit_metadata"}, {"type": "string", "value": "created_by"},
            {"type": "string", "value": "namespace"}
          ]}
        ]},
        {"index": 1, "terms": [
          {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
          {"type": "var", "value": "decision"}, {"type": "string", "value": "request"}
        ]}
      ],
      [
        {"index": 0, "terms": [
          {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
          {"type": "string", "value": "https://id.example.test"},
          {"type": "ref", "value": [
            {"type": "var", "value": "input"}, {"type": "string", "value": "entity"},
            {"type": "string", "value": "audit_metadata"}, {"type": "string", "value": "created_by"},
            {"type": "string", "value": "namespace"}
          ]}
        ]},
        {"index": 1, "terms": [
          {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
          {"type": "string", "value": "alice"},
          {"type": "ref", "value": [
            {"type": "var", "value": "input"}, {"type": "string", "value": "entity"},
            {"type": "string", "value": "audit_metadata"}, {"type": "string", "value": "created_by"},
            {"type": "string", "value": "id"}
          ]}
        ]},
        {"index": 2, "terms": [
          {"type": "ref", "value": [{"type": "var", "value": "eq"}]},
          {"type": "var", "value": "decision"},
          {"type": "array", "value": [{"type": "string", "value": "form"}, {"type": "string", "value": "item:update"}]}
        ]}
      ]
    ]
  }
}
```

OPA has substituted the caller's issuer and subject as string literals. Each inner array is one branch; its expressions must all hold. The decoder takes out the `eq(decision, …)` term and routes the remaining conditions by label:

| Decision label | Remaining row condition | Used for |
| --- | --- | --- |
| `"request"` | `entity.audit_metadata.created_by.namespace == "https://id.example.test"` | Read filter (`WHERE`) |
| `["form", "item:update"]` | Same namespace check **and** `entity.audit_metadata.created_by.id == "alice"` | Boolean field in `SELECT` for the update form |

For the same input, the ordinary `data.contentgrid.appserver.allow == true` query returned only the namespace equality (the first expression above), with no label binding. The anonymous batch request produced `{"result":{}}`: no branches, so there is no request grant or form grant. For Alice, the absent `item:delete` branch means no delete form, not a denial of her read request.

## SQL: filter by read permission, project write permissions

OPA doesn't fetch documents or see the page. Appserver passes the original request predicate and the separate action predicates through `AuthorizationContext` to the query engine. `TemplatePermissionProjection` uses the existing jOOQ predicate translator to turn each **distinct, nonconstant** action predicate into a typed boolean field. Equal predicates share a field. Constant true labels are carried without a column; false, unsupported, or SQL `NULL` results do not advertise a form.

For the captured response above, the [customer model](../contentgrid-appserver-integration-test/src/testFixtures/resources/application-model.json) maps `created_by.namespace` and `created_by.id` to `audit_metadata__created_by_ns` and `audit_metadata__created_by_id`. The resulting list query has this shape (text normalization, other attributes, and pagination omitted):

```sql
SELECT c.id,
       (c.audit_metadata__created_by_ns = :issuer
        AND c.audit_metadata__created_by_id = :subject) AS "_template_permission_0"
FROM customer AS c
WHERE c.audit_metadata__created_by_ns = :issuer;
```

The bound `:issuer` and `:subject` are `https://id.example.test` and `alice`. If Bob created a row under the same issuer, Alice can still read it, but its projected update flag is false.

For example, consider an illustrative customer policy with a read limit of 100, a lower edit limit shared by `item:update` and `relation:add:invoices`, and `item:delete` bound to one UUID. The page fetch has this shape (columns and binding syntax abbreviated):

```sql
SELECT c.id, c.vat, c.total_spend,
       (c.total_spend <= :edit_limit) AS "_template_permission_0",
       (c.id = CAST(:deletable_id AS uuid)) AS "_template_permission_1"
FROM customer AS c
WHERE c.total_spend <= 100                  -- current request's read predicate
ORDER BY c.id
LIMIT :page_fetch OFFSET :offset;
```

The first projected value controls **both** update and add; the second controls delete independently for each row. Neither expression is a `WHERE` condition. A readable customer that can't be edited is still returned. A canonical UUID from an OPA string literal becomes a UUID bind value rather than casting the PK column to text. Relation predicates can add correlated subqueries to this same `SELECT`; they do not issue separate queries. The real customer fixture also covers constant permissions: its tenant-header update and add decisions need no SQL column, while delete still needs the ID comparison.

| Response | Where the permissions are evaluated |
| --- | --- |
| Collection | Add the columns to the paginated row `SELECT`. Search filters, read filter, sort and pagination are unchanged. The optional pagination count does not evaluate form permissions. |
| Single item | Add the columns beside the existing `_allow_read` projection in the primary-key lookup. A missing row stays `404`; an existing unreadable row stays `403`. |
| Create | Add the columns to the existing post-insert authorization read **after** relations are linked, so relation-dependent forms see the final state. No permission-only read is added. |

The mapper carries the true labels with `EntityData`/`EntityInstance` as internal metadata, not response attributes. The HAL-FORMS assembler adds only model-supported forms with a true label; it does no authorization I/O. Permission-dependent item and collection GET responses are private. A versioned item's HTTP ETag includes its visible form keys so changing permissions alone can invalidate a stale form response. The self link still supplies the entity version for writes.

Sources: [jOOQ projection](../contentgrid-appserver-query-engine-impl-jooq/src/main/java/com/contentgrid/appserver/query/engine/jooq/TemplatePermissionProjection.java), [row-fetch paths](../contentgrid-appserver-query-engine-impl-jooq/src/main/java/com/contentgrid/appserver/query/engine/jooq/JOOQQueryEngine.java), [assembler](../contentgrid-appserver-rest/src/main/java/com/contentgrid/appserver/rest/entity/assembler/EntityDataRepresentationModelAssembler.java), and [SQL tests, including projection deduplication](../contentgrid-appserver-query-engine-impl-jooq/src/test/java/com/contentgrid/appserver/query/engine/jooq/JOOQQueryEngineTest.java).

## What the POC demonstrates

The [appserver integration tests](../contentgrid-appserver-integration-test/src/test/java/com/contentgrid/appserver/integration/test/opa/OpaHalFormsPermissionsTest.java) run against PostgreSQL and a real OPA sidecar. They check different form sets on two rows of one page, that a write can be denied despite its form being advertised, and that form permissions don't add a database statement. Fixture measurements:

| Request | HAL-FORMS batch compiles | HAL-FORMS SQL statements | Plain HAL SQL statements |
| --- | ---: | ---: | ---: |
| `GET /customers?_size=1` (another page exists) | 1 | 5 | 5 |
| `GET /customers?_size=100` (all fixture rows fit) | 1 | 1 | 1 |
| `POST /orders` with a customer relation | 1 | 4 | 4 |

The 5-statement case includes the existing count and its savepoint/timeout bookkeeping. Plain HAL does not use the batch client; it still does its normal OPA authorization. These are round-trip counts, not a latency benchmark.

### One statement does not guarantee page-bounded work

Form permissions don't affect which rows qualify or how they are ordered. But the POC puts the permission expressions in the same `SELECT` that applies `OFFSET` and `LIMIT`. PostgreSQL can evaluate a projected expression **before** the `Limit` node discards skipped rows, or precompute a hash of relation matches. Deduplicating predicates doesn't prevent either plan.

A synthetic `EXPLAIN (ANALYZE, BUFFERS)` probe on PostgreSQL 15.20, 17.12, 18.7, and 19.0 used 20,000 invoices, 60,000 invoice–product links, and a projected `EXISTS` check. Both query shapes fetched 16 rows (`15` display rows plus the POC's lookahead). All four versions showed the same behavior:

| Relation check | POC-style flat `SELECT` | Page selected first in a materialized CTE |
| --- | --- | --- |
| Row-dependent check at `OFFSET 9000` | 9,016 subplan executions, including skipped rows | 16 subplan executions |
| Check eligible for a hash at `OFFSET 0` | Scanned all 60,000 links once to build the hash | Used indexed link lookups for the 16 fetched rows in this probe |

At the deep offset, relation-subplan local buffer hits went from 94,638 to 170 on 18.7 and from 92,786 to 167 on 19.0. These count accesses to cached buffers, including repeated hits, not disk reads or elapsed time.

These are internal operations in a single statement, not extra SQL round trips. The original offset/scan work still exists in the page-first query; what changes is where permission evaluation runs. If this moves beyond the POC, select the authorized page in an inner query (including the existing filter, order and pagination), then project permissions in the outer query. Relation checks should start from those page IDs, and representative `EXPLAIN ANALYZE` plans should confirm the index usage and amount of work. The POC does **not** implement this page boundary.

Verified: 19 appserver tests for each of OPA `1.15.2-static`, `1.22.0`, and `1.23.0-debug`, and 6 focused Scribe tests, including generated policy on real OPA. To reproduce the appserver portion with Docker:

```sh
for tag in 1.15.2-static 1.22.0 1.23.0-debug; do
  ./gradlew -Popa.test.image=openpolicyagent/opa:$tag \
    :contentgrid-appserver-integration-test:test \
    --tests '*OpaHalFormsPermissionsTest' --tests '*OpaLegacyPolicyBundleTest' \
    --tests '*OpaResidualAuthorizationTest' --tests '*PolicyBundleEndpointTest' || exit
done
```

## POC boundaries

- This is not a general Rego-to-SQL evaluator. Capability labels must be static strings. Unsupported residuals on a valid form branch are omitted; a malformed or dynamic label can fail the whole batch. Validate custom policies against the supported residual shape before a production rollout.
- The representation tag works with `If-Match` on writes; write-time `If-None-Match` with that tag is not supported by the POC. Create responses still use the raw entity version as their tag and do not receive the new private-cache headers. A production rollout also needs end-to-end coverage for wildcard and mixed `Accept` headers.
- Scribe's generation was tested separately. The appserver tests use blueprint fixtures, not a deployed release with a Scribe-generated blueprint. Scribe's `appserverVersion` in `scribe-generator/build.gradle` was **not** bumped: it pins the application-model artifacts, whose manifest version supplies Scribe's `ContentGrid-Appserver-Image` tag. A paired release and production performance testing are out of scope for this POC.
- Implementation is on `feat/permission-aware-hal-forms` in the appserver and Scribe worktrees. Nothing was merged or published.
