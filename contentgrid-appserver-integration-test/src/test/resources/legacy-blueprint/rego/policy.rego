# A legacy policy bundle: it authorizes every authenticated request through `allow` and has no
# `hal_form_permissions` capability rules. The appserver still bundles its own HAL-FORMS adapter, but that
# adapter has no form branch to answer, so the request is authorized and no item forms are advertised.
package ${system.policy.package}

import rego.v1

default allow := false

allow if {
	input.auth.authenticated == true
}
