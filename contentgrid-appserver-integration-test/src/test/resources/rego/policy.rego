# Policy used by the OPA integration tests. It lives at the blueprint artifact's rego/policy.rego, so the OPA
# container pulls it as a bundle from /actuator/policybundle rather than being handed it by the test.
#
# The capability rules at the bottom are the optional `hal_form_permissions` contract. They intentionally mix
# independent cases so the integration tests can prove the appserver does not flatten them:
# - item:delete is bound to a row id coming from the caller's claims
# - item:update is guarded by a tenant header
# - relation clear is not granted even though relation add is
# - order item:update only holds when the order has a customer relation
# - startswith and an attribute that does not exist on the entity are not usable row predicates
package ${system.policy.package}

import rego.v1

default allow := false

# Any authenticated user may create customers, orders and invoices, so tests can seed data through the REST API.
allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method == "POST"
	count(input.request.path) == 1
	input.request.path[0] in {"customers", "orders", "invoices"}
}

# Authenticated users may only see customers whose total_spend is at most 100. The request predicate is verified
# with input.entity unknown, so it becomes a residual row predicate.
allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method in {"GET", "HEAD"}
	count(input.request.path) <= 2
	input.request.path[0] == "customers"
	input.entity.total_spend <= 100
}

# Orders and invoices are readable so the tests can inspect their form capabilities.
allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method in {"GET", "HEAD"}
	count(input.request.path) <= 2
	input.request.path[0] == "orders"
}

allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method in {"GET", "HEAD"}
	count(input.request.path) <= 2
	input.request.path[0] == "invoices"
}

# The update endpoint is real request authorization: a mutation needs the tenant header. This is deliberately
# stricter than the capability below, so an advertised form can still be rejected by the mutation itself.
allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method in {"PUT", "PATCH"}
	count(input.request.path) == 2
	input.request.path[0] == "customers"
	input.request.headers["x-tenant"] == ["acme"]
}

# The delete endpoint is authorized by a separate header, not by the row-id capability.
allow if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.method == "DELETE"
	count(input.request.path) == 2
	input.request.path[0] == "customers"
	input.request.headers["x-delete-token"] == ["yes"]
}

# Update is allowed when the caller presents the tenant header.
hal_form_permissions contains "item:update" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "customers"
	input.request.headers["x-tenant"] == ["acme"]
}

# Delete is allowed only on the row whose id is in the caller's claims.
hal_form_permissions contains "item:delete" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "customers"
	input.entity.id == input.auth.principal.deletable_id
}

# Adding invoices is allowed; clearing the relation is not, although item update is.
hal_form_permissions contains "relation:add:invoices" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "customers"
	input.request.headers["x-tenant"] == ["acme"]
}

# The order update hint depends on the relation created after the insert.
hal_form_permissions contains "item:update" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "orders"
	input.entity.customer.vat != ""
}

# An unsupported residual: startswith cannot be translated into a row predicate, so it must not be advertised.
hal_form_permissions contains "item:delete" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "invoices"
	startswith(input.entity.number, "X")
}

# A predicate the SQL projection cannot translate: orders have no vat attribute, so this label is omitted.
hal_form_permissions contains "relation:set:shippingAddress" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "orders"
	input.entity.vat == "unknown"
}

# An action label no template consumes: it must be ignored without affecting the actual request.
hal_form_permissions contains "item:teleport" if {
	input.auth.authenticated == true
	input.auth.principal.kind == "user"
	input.request.path[0] == "customers"
}
