package com.contentgrid.appserver.autoconfigure.opa;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.registry.ApplicationNameExtractor;
import com.contentgrid.appserver.registry.ApplicationResolver;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaBatchCompileClient;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaInputProvider;
import com.contentgrid.appserver.security.opa.authorization.AppserverOpaPolicyDecisionPointClient;
import com.contentgrid.appserver.security.opa.authorization.EntityPathSegments;
import com.contentgrid.opa.client.OpaClient;
import com.contentgrid.thunx.opa.autoconfigure.OpaProperties;
import com.contentgrid.thunx.pdp.PolicyDecisionPointClient;
import com.contentgrid.thunx.pdp.opa.OpaInputProvider;
import com.contentgrid.thunx.pdp.opa.OpaQueryProvider;
import com.contentgrid.thunx.pdp.opa.OpenPolicyAgentPDPClient;
import com.contentgrid.thunx.webmvc.autoconfigure.WebMvcAbacAutoConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.Authentication;

/**
 * Registered {@code before} {@link WebMvcAbacAutoConfiguration} so these bean definitions exist by the time
 * {@code WebMvcAbacAutoConfiguration.servletOpaInputProvider()} and {@code servletPdpClient()}'s
 * {@code @ConditionalOnMissingBean} are evaluated, making them back off in favor of the appserver-specific
 * provider and client instead of registering their generic defaults.
 */
@AutoConfiguration(before = WebMvcAbacAutoConfiguration.class)
@ConditionalOnClass(OpaInputProvider.class)
@ConditionalOnWebApplication(type = Type.SERVLET)
public class OpaInputProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    OpaInputProvider<Authentication, HttpServletRequest> appserverOpaInputProvider() {
        return new AppserverOpaInputProvider();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(value = "contentgrid.thunx.abac.source", havingValue = "opa")
    @ConditionalOnProperty("opa.service.url")
    AppserverOpaBatchCompileClient appserverOpaBatchCompileClient(OpaProperties opaProperties) {
        return new AppserverOpaBatchCompileClient(URI.create(opaProperties.getService().getUrl()));
    }

    /**
     * Authorizes through one batch compile when the request can render HAL-FORMS item templates, and falls back
     * to the standard OPA authorization for every other request. Without an application model no request
     * addresses a configured entity, so every request keeps the standard authorization.
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(value = "contentgrid.thunx.abac.source", havingValue = "opa")
    @ConditionalOnProperty("opa.service.url")
    PolicyDecisionPointClient<Authentication, HttpServletRequest> appserverOpaPolicyDecisionPointClient(
            OpaClient opaClient,
            OpaQueryProvider<HttpServletRequest> queryProvider,
            OpaInputProvider<Authentication, HttpServletRequest> inputProvider,
            AppserverOpaBatchCompileClient batchCompileClient,
            ObjectProvider<ApplicationResolver> applicationResolvers,
            ObjectProvider<ApplicationNameExtractor> applicationNameExtractors) {
        return new AppserverOpaPolicyDecisionPointClient(
                new OpenPolicyAgentPDPClient<>(opaClient, queryProvider, inputProvider),
                batchCompileClient,
                queryProvider,
                inputProvider,
                entityPathSegments(applicationResolvers.getIfAvailable(), applicationNameExtractors.getIfAvailable()));
    }

    private static EntityPathSegments entityPathSegments(ApplicationResolver applicationResolver,
            ApplicationNameExtractor applicationNameExtractor) {
        if (applicationResolver == null || applicationNameExtractor == null) {
            return request -> Set.of();
        }
        return request -> {
            Application application = applicationResolver.resolve(applicationNameExtractor.extract(request));
            return application.getEntities().stream()
                    .map(Entity::getPathSegment)
                    .map(PathSegmentName::getValue)
                    .collect(Collectors.toUnmodifiableSet());
        };
    }
}
