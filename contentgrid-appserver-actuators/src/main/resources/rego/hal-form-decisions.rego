# Bundled by the appserver next to the blueprint policy, so an OPA sidecar serves it together with the
# policy it describes. It combines the actual request decision with the policy's optional HAL-FORMS
# capabilities in one set, which lets the appserver partial-evaluate both in a single /v1/compile.
#
# The appserver queries this set as data.<policy package>.hal_form_batch.v1[decision]. Only the unwrapped
# string "request" authorizes the request itself; each capability is wrapped as ["form", <action>] so that a
# capability can never be mistaken for that decision.
package ${system.policy.package}.hal_form_batch

import rego.v1

v1 contains "request" if {
	data.${system.policy.package}.allow == true
}

v1 contains ["form", capability] if {
	some capability in data.${system.policy.package}.hal_form_permissions
}
