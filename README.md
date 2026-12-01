# ContentGrid Appserver

This project is the heart of ContentGrid. It will serve as the API server for ContentGrid user applications.

## Project Structure

The project is organized into modules:

- **contentgrid-appserver-actuators**: Custom Contentgrid actuators (e.g. webhooks and policy definitions).
- **contentgrid-appserver-app**: Minimal spring boot application with configuration for an example application in testFixtures.
- **contentgrid-appserver-application-model**: Core domain model for applications including:
  - Entities and attributes
  - Relationships (One-to-One, One-to-Many, Many-to-One, Many-to-Many)
  - Constraints (Required, Unique, Allowed Values)
  - Search filters (Exact, Prefix)
- **contentgrid-appserver-application-model-json**: Serialization and deserialization of Applications.
- **contentgrid-appserver-autoconfigure**: Autoconfiguration for appserver applications.
- **contentgrid-appserver-blueprintartifact-impl-fs**: Implementation of domain SPI, for loading files from a blueprint artifact on filesystem (e.g. directory, classpath or zip file).
- **contentgrid-appserver-blueprintartifact-impl-s3**: Implementation of domain SPI, for loading files from a blueprint artifact over s3.
- **contentgrid-appserver-blueprintartifact-impl-utils**: Blueprint artifact utilities.
- **contentgrid-appserver-contentstore-api**: Defines interfaces and data structures to query object storage.
- **contentgrid-appserver-contentstore-impl-fs**: Implementation of contentstore API, using filesystem storage.
- **contentgrid-appserver-contentstore-impl-s3**: Implementation of contentstore API, using S3-compatible storage.
- **contentgrid-appserver-contentstore-impl-encryption**: Encryption wrapper around any contentstore implementation
- **contentgrid-appserver-contentstore-impl-utils**: Content utils for dealing with input and output streams.
- **contentgrid-appserver-domain**: Core domain layer defining apis and implementations to deal with entities, relations and content.
- **contentgrid-appserver-domain-spi**: Defines interfaces and datastructures that are used by the domain layer to access its dependencies.
- **contentgrid-appserver-domain-values**: Defines core data structures for representing input and output data.
- **contentgrid-appserver-events**: Implementation to send change events to RabbitMQ.
- **contentgrid-appserver-platform**: Platform defining dependencies for contentgrid-appserver.
- **contentgrid-appserver-query-engine-api**: Defines interfaces and data structures to query database.
- **contentgrid-appserver-query-engine-impl-jooq**: Implementation of *contentgrid-appserver-query-engine-api* using [JOOQ](https://www.jooq.org/).
- **contentgrid-appserver-rest**: Defines the rest layer for interacting with entities, relations and content.
- **contentgrid-appserver-spring-boot-starter**: Spring boot starter for ContentGrid appserver applications.
- **contentgrid-appserver-webjars**: ContentGrid module to embed and serve webjars like Swagger UI.

## Configure your app

Most properties are prefixed with `contentgrid.appserver`. System identity and event properties use the `contentgrid` prefix.

### Application model

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.appserver.application-model` | Path to an application model JSON file (e.g. `classpath:my-app.json`). When set, loads the model from this resource. When absent, the model is loaded from the blueprint artifact defined by `contentgrid.appserver.blueprint-artifact.location`. | — | No |

### Blueprint artifact

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.appserver.blueprint-artifact.location` | Location of the blueprint artifact that contains the blueprint files. Accepts `classpath:`, `file:`, `zip:` and `s3:` URIs. | `classpath:.` | No |

### Content store

The content store type is selected with `contentgrid.appserver.content-store.type`.

| Value | Description |
|---|---|
| `ephemeral` | Stores files in a temporary directory. Data is lost on restart. Useful for development. |
| `fs` | Stores files on the local filesystem at a configurable path. |
| `s3` | Stores files in an S3-compatible object store (e.g. MinIO or AWS S3). |

#### Filesystem (`type=fs`)

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.appserver.content.fs.path` | Directory path where content files are stored. | — | Yes |

#### S3 (`type=s3`)

| Property                                                        | Description                                                                                                          | Default | Required |
|-----------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|---------|----------|
| `contentgrid.appserver.content.s3.url`                          | S3 endpoint URL (e.g. `https://s3.amazonaws.com` or a MinIO URL).                                                    | —       | Yes      |
| `contentgrid.appserver.content.s3.bucket`                       | Name of the S3 bucket to use.                                                                                        | —       | Yes      |
| `contentgrid.appserver.content.s3.access-key`                   | S3 access key ID.                                                                                                    | —       | Yes      |
| `contentgrid.appserver.content.s3.secret-key`                   | S3 secret access key.                                                                                                | —       | Yes      |
| `contentgrid.appserver.content.s3.region`                       | Region identifier (e.g. `eu-west-1`).                                                                                | `none`  | No       |
| `contentgrid.appserver.content.s3.path-style-access`            | Use path-style access (`https://endpoint/bucket/key`) instead of virtual-host style (`https://bucket.endpoint/key`). | `true`  | No       |
| `contentgrid.appserver.content.s3.connection-pool-size`         | Maximum number of concurrent HTTP connections. `0` disables connection re-use entirely.                              | `0`     | No       |
| `contentgrid.appserver.content.s3.connection-pool-idle-timeout` | How long idle connections are kept alive. Accepts Spring `Duration` format.                                          | `60s`   | No       |
| `contentgrid.appserver.content.s3.connection-timeout`           | How long to wait when establishing a connection before giving up and timing out. Accepts Spring `Duration` format.   | `2s`    | No       |
| `contentgrid.appserver.content.s3.read-timeout`                 | How long to wait when reading from a connection before giving up and timing out. Accepts Spring `Duration` format.   | `30s`   | No       |
| `contentgrid.appserver.content.s3.write-timeout`                | How long to wait when writing to a connection before giving up and timing out. Accepts Spring `Duration` format.     | `30s`   | No       |

### Content encryption

Whether content is transparently encrypted before being written to the content store is configured per application, with
the `settings.contentEncryption.enabled` property of the application blueprint. The algorithms that are used are
configured on the appserver itself.

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.appserver.content.encryption.wrapper.algorithms` | List of key wrapping algorithms to use. Supported value: `NONE` (unencrypted symmetric key). | `NONE` | No |
| `contentgrid.appserver.content.encryption.engine.algorithms` | List of content encryption algorithms to use. The first algorithm is used for encryption, all algorithms are used for decryption. Supported values: `AES128_CTR`, `AES192_CTR`, `AES256_CTR`, `ALFRESCO` (decryption only). | `AES128_CTR` | No |

### Query engine

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.appserver.query-engine.count.timeout` | Maximum time allowed for a count query before falling back to estimate. Accepts Spring `Duration` format (e.g. `500ms`, `5s`). | `500ms` | No |
| `contentgrid.appserver.query-engine.bootstrap-tables` | Controls database table lifecycle on startup. `NONE` does nothing, `CREATE` creates tables, `CREATE_DROP` creates on start and drops on stop. | `NONE` | No |

#### Entity versioning schema

An entity with `"versioningEnabled": true` in the application blueprint keeps a typed revision history in a
`<table>_history` table next to its current table. Every successful change copies the resulting current row into that
table as one revision, in the same transaction; a metadata no-op or a rejected write adds no revision. The revision
number is stored in `revision_number`, next to the server-generated `label` and `created_at`; these columns, together
with the `entity_id` foreign key to the current row, are reserved. Because PostgreSQL silently truncates long
identifiers, a versioned entity table name is limited to 55 bytes. Deleting the current row deletes its history
through `ON DELETE CASCADE`.

With `bootstrap-tables` set to `CREATE` or `CREATE_DROP`, the history tables are created and every existing current row
receives revision 1 with label `Baseline`. That backfill is repeatable: restarting the Appserver does not create a
second baseline and never rewrites existing revisions.

Deployments that manage their schema with database migrations (the default `NONE`) must create the history table and its
baseline revision in their deployment migration. When that did not happen, writes to the entity are refused instead of
silently dropping revisions. Enabling versioning on a populated database therefore follows this sequence:

1. Pause writes to the entity on all Appserver instances.
2. Run the deployment migration: create `<table>_history` and backfill revision 1 with label `Baseline` from every
   current row.
3. Deploy the application model with `"versioningEnabled": true` and resume writes on version-aware instances only.

Entities that are the endpoint of a relation cannot enable versioning; the application model rejects that.

### System

These properties identify the running deployment and are used by both the actuator and event modules.

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.system.deployment-id` | Unique identifier of the deployment. | — | No |
| `contentgrid.system.application-id` | Unique identifier of the application. | — | No |
| `contentgrid.system.policy-package` | OPA policy package name used by the policy actuator. | — | No |
| `contentgrid.variables` | Arbitrary key-value pairs made available as application variables (e.g. `contentgrid.variables.my-key=value`). | — | No |

### Events

| Property | Description | Default | Required |
|---|---|---|---|
| `contentgrid.events.webhook-config-url` | URL to fetch the webhook configuration from. | — | No |
| `contentgrid.events.rabbitmq.routing-key` | RabbitMQ routing key used when publishing change events. | `contentgrid.events` | No |
| `contentgrid.events.rabbitmq.enabled` | Whether RabbitMQ is enabled. | `true` | No |

## Version history API

An entity with `"versioningEnabled": true` advertises its read-only history through HAL links. Clients follow those
links; the version URLs are not constructed by the client. Unversioned entities keep their current API and advertise
no history. The `.versions` path segment is reserved at the item property position: an application model cannot use it
as a content attribute or relation endpoint path segment.

### Current item

| Link relation | Present on | Description |
|---|---|---|
| `cg:version-history` | Current item of a versioned entity | The paginated history collection |
| `cg:current-version` | Current item and every page of the history collection | The revision that matches the current state |

`cg:current-version` may be absent when the caller may not read any revision of the item.

### History collection

`GET /{entityPathSegment}/{id}/.versions` returns a normal HAL page. The revisions are embedded under
`cg:version`, newest first, and are filtered to the revisions the caller may read before paging and counting:

```json
{
  "_links": {
    "self": { "href": ".../company-invoices/{id}/.versions" },
    "next": { "href": "...?_cursor=..." },
    "cg:current-version": { "href": ".../company-invoices/{id}/.versions/3" }
  },
  "_embedded": {
    "cg:version": [
      {
        "revisionNumber": 3,
        "label": "Metadata updated",
        "createdAt": "2025-11-27T16:20:00Z",
        "_links": { "self": { "href": ".../company-invoices/{id}/.versions/3" } }
      }
    ]
  },
  "page": { "total_items_exact": 3 }
}
```

`label` and `createdAt` are server-generated. An unknown item, or one without readable revisions, has an empty
`cg:version` array. An entity without versioning returns `404`.

### Historical item

`GET /{entityPathSegment}/{id}/.versions/{revisionNumber}` returns the entity representation of that
snapshot. Its attributes belong to the revision, the server-generated metadata is grouped under `revision`, and the
usual links are resolved against the snapshot:

```json
{
  "id": "...",
  "billing_month": "2025-11",
  "revision": { "revisionNumber": 1, "label": "Created", "createdAt": "2025-11-27T16:10:00Z" },
  "_links": {
    "self": { "href": ".../company-invoices/{id}/.versions/1" },
    "cg:current-item": { "href": ".../company-invoices/{id}" },
    "profile": { "href": ".../profile/company-invoices" },
    "cg:content": [ { "name": "document", "href": ".../company-invoices/{id}/.versions/1/content/document" } ]
  }
}
```

There are no write templates, relation links or other mutation affordances. A content attribute that was absent from
the snapshot has no `cg:content` link, and its content URL returns `404`; it never falls back to the current file.

### Historical content

`GET` and `HEAD` on `/{entityPathSegment}/{id}/.versions/{revisionNumber}/content/{contentPathSegment}`
serve the bytes that belong to that revision with the same `Content-Type`, `Content-Disposition` filename and byte-range
behaviour as the current content endpoint. A historical file has no `ETag`; the current item keeps its existing
`ETag` and `If-Match` semantics.

### Authorization

Every history request requires read access to both the current item and the specific historical snapshot, evaluated
with the entity's normal read policy against the snapshot metadata. A revision that fails either check is omitted from
the collection and its counts, and its item and content URLs return `404`, so a denied revision does not reveal that it
exists. All version URLs are read-only: `PUT`, `POST`, `PATCH` and `DELETE` return `405 Method Not Allowed`.

## Development

### Building the Project

```bash
./gradlew build
```

### Running Tests

```bash
./gradlew test
```

### Code Coverage

Code coverage reports are generated using JaCoCo and can be found in the `build/reports/jacoco` directory after running tests.

### Breaking changes

Appserver will crash on startup when the blueprint artifact contains a `format_version` that's not supported by appserver. This is to avoid running into problems with breaking changes in the format of a blueprint.
Update the versions listed in `BlueprintFormatVersionValidator.SUPPORTED_BLUEPRINT_FORMAT_VERSIONS` when you update appserver to make it compatible with such a breaking change.

