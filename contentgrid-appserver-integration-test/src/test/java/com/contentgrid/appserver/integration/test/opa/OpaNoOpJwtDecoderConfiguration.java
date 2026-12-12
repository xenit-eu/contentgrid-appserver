package com.contentgrid.appserver.integration.test.opa;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Only needs to be present so
 * {@link com.contentgrid.appserver.autoconfigure.security.DefaultSecurityAutoConfiguration#securityFilterChain}'s
 * {@code ObjectProvider<JwtDecoder.class>} is satisfied; tests authenticate with a post-processor instead.
 */
@TestConfiguration(proxyBeanMethods = false)
public class OpaNoOpJwtDecoderConfiguration {

    @Bean
    JwtDecoder jwtDecoder() {
        return token -> {
            throw new UnsupportedOperationException("decode() should never be called in this test");
        };
    }
}
