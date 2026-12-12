package com.contentgrid.appserver.security.opa.authorization;

/**
 * Thrown when a batch compile response cannot be turned into a request decision the appserver can trust.
 * <p>
 * An undecodable decision is never approximated: callers may deny the request, but must not treat this as an
 * allow. The message leaves the policy labels and the residual details out, so it can be surfaced without
 * exposing policy internals.
 */
public class UnusablePolicyDecisionException extends RuntimeException {

    public UnusablePolicyDecisionException(String reason) {
        super(reason);
    }
}
