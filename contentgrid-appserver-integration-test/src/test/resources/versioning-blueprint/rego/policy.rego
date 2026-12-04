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
	not is_company_invoice_version_request
}

# The version history and the historical files are read-only routes under the item:
# /company-invoices/{id}/.versions[/{revision}[/content/{attribute}]].
is_company_invoice_version_request if {
	input.request.path[0] == "company-invoices"
	input.request.path[2] == ".versions"
}

# A platform administrator may transfer an invoice to another company. This rule does not reference input.entity, so
# partial evaluation resolves it to true and the owner predicate of the rule above is not applied to the transfer.
allow if {
	input.auth.authenticated == true
	input.auth.principal.role == "admin"
	input.request.method == "PATCH"
	input.request.path[0] == "company-invoices"
}

# Historical reads use the same company predicate as the current item; they have no write routes.
allow if {
	input.auth.authenticated == true
	input.request.method in {"GET", "HEAD"}
	is_company_invoice_version_request
	input.entity.company == input.auth.principal.company
}
