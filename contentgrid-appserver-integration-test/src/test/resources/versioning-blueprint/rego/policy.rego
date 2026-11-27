# Policy used by EntityVersionIntegrationTest. It lives in the rego folder of the blueprint artifact that this test
# configures, so the OPA container pulls it as a bundle from /actuator/policybundle instead of being handed to it by
# the test.
package ${system.policy.package}

import rego.v1

default allow := false

# Any authenticated user may create company invoices, so tests can seed data through the REST API.
# This rule never touches input.entity, so partial evaluation resolves it immediately - no residual.
allow if {
	input.auth.authenticated == true
	input.request.method == "POST"
	input.request.path == ["company-invoices"]
}

# Authenticated users may only read and change company invoices of their own company.
# input.entity is the declared 'unknown' during partial evaluation, so this produces a residual expression on the
# company of the row (<entity>.company == <principal>.company) instead of a plain boolean. The appserver applies that
# residual predicate to the current row and to the historical revision separately.
allow if {
	input.auth.authenticated == true
	input.request.method in {"GET", "HEAD", "PATCH", "PUT", "DELETE"}
	is_company_invoice_request
	input.entity.company == input.auth.principal.company
}

is_company_invoice_request if {
	input.request.path[0] == "company-invoices"
}

# A platform administrator may transfer an invoice to another company. This rule does not reference input.entity, so
# partial evaluation resolves it to true and the owner predicate of the rule above is not applied to the transfer.
allow if {
	input.auth.authenticated == true
	input.auth.principal.role == "admin"
	input.request.method == "PATCH"
	input.request.path[0] == "company-invoices"
}

# The version history and the historical files live in the platform namespace, next to the current item paths.
is_company_invoice_request if {
	input.request.path[0] == ".contentgrid"
	input.request.path[1] == "versions"
	input.request.path[2] == "company-invoices"
}
