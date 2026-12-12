package com.contentgrid.appserver.autoconfigure.opa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.values.ApplicationName;
import com.contentgrid.appserver.registry.ApplicationNameExtractor;
import com.contentgrid.appserver.registry.ApplicationResolver;
import com.contentgrid.appserver.registry.SingleApplicationResolver;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaBatchCompileClient;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaInputProvider;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaPolicyDecisionPointClient;
import com.contentgrid.thunx.opa.autoconfigure.OpaClientAutoConfiguration;
import com.contentgrid.thunx.pdp.PolicyDecisionPointClient;
import com.contentgrid.thunx.pdp.opa.OpaInputProvider;
import com.contentgrid.thunx.pdp.opa.OpenPolicyAgentPDPClient;
import com.contentgrid.thunx.webmvc.autoconfigure.WebMvcAbacAutoConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;

class OpaInputProviderAutoConfigurationTest {

    private static final String SIDECAR_PROPERTIES = "contentgrid.thunx.abac.source=opa";

    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    OpaInputProviderAutoConfiguration.class,
                    OpaClientAutoConfiguration.class,
                    WebMvcAbacAutoConfiguration.class
            ));

    @Test
    void usesTheAppserverInputProviderInsteadOfTheGenericServletOne() {
        contextRunner
                .withPropertyValues(SIDECAR_PROPERTIES, "opa.service.url=http://localhost:8181")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(OpaInputProvider.class);
                    assertThat(context.getBean(OpaInputProvider.class)).isInstanceOf(AppserverOpaInputProvider.class);
                });
    }

    @Test
    void registersTheBatchPolicyDecisionPointClientInSidecarMode() {
        contextRunner
                .withPropertyValues(SIDECAR_PROPERTIES,
                        "opa.service.url=http://localhost:8181",
                        "opa.query=data.contentgrid.appserver.allow == true")
                .withBean(ApplicationResolver.class, () -> new SingleApplicationResolver(mock(Application.class)))
                .withBean(ApplicationNameExtractor.class, () -> request -> ApplicationName.of("default"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PolicyDecisionPointClient.class);
                    assertThat(context.getBean(PolicyDecisionPointClient.class))
                            .isInstanceOf(AppserverOpaPolicyDecisionPointClient.class);
                    assertThat(context).hasSingleBean(AppserverOpaBatchCompileClient.class);
                });
    }

    @Test
    void registersThePolicyDecisionPointClientWithoutAnApplicationModel() {
        contextRunner
                .withPropertyValues(SIDECAR_PROPERTIES, "opa.service.url=http://localhost:8181")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PolicyDecisionPointClient.class);
                    assertThat(context.getBean(PolicyDecisionPointClient.class))
                            .isInstanceOf(AppserverOpaPolicyDecisionPointClient.class);
                });
    }

    @Test
    void keepsTheThunxDefaultClientWithoutSidecarMode() {
        contextRunner
                .withPropertyValues("opa.service.url=http://localhost:8181")
                .withBean(ApplicationResolver.class, () -> new SingleApplicationResolver(mock(Application.class)))
                .withBean(ApplicationNameExtractor.class, () -> request -> ApplicationName.of("default"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(AppserverOpaBatchCompileClient.class);
                });
    }

    @Test
    void backsOffForACustomPolicyDecisionPointClient() {
        contextRunner
                .withPropertyValues(SIDECAR_PROPERTIES, "opa.service.url=http://localhost:8181")
                .withUserConfiguration(CustomPolicyDecisionPointClientConfiguration.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PolicyDecisionPointClient.class);
                    assertThat(context).doesNotHaveBean(AppserverOpaPolicyDecisionPointClient.class);
                    assertThat(context).getBean(PolicyDecisionPointClient.class)
                            .isNotInstanceOf(OpenPolicyAgentPDPClient.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomPolicyDecisionPointClientConfiguration {

        @Bean
        PolicyDecisionPointClient<Authentication, HttpServletRequest> customPolicyDecisionPointClient() {
            return mock(PolicyDecisionPointClient.class);
        }
    }
}
