package com.contentgrid.appserver.rest;

import com.contentgrid.appserver.domain.include.Include;
import com.contentgrid.appserver.domain.include.Includes;
import com.contentgrid.appserver.exception.InvalidIncludesParameterException;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.hateoas.server.mvc.UriComponentsContributor;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class IncludesArgumentResolver implements HandlerMethodArgumentResolver, UriComponentsContributor {

    public static final String INCLUDE_NAME = "_include";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == Includes.class;
    }

    @Override
    public @Nullable Object resolveArgument(MethodParameter parameter, @Nullable ModelAndViewContainer mavContainer,
                                            NativeWebRequest webRequest, @Nullable WebDataBinderFactory binderFactory) throws Exception {
        String[] includeValues = webRequest.getParameterValues(INCLUDE_NAME);
        if (includeValues == null) return Includes.none();
        Set<Include> includes = Arrays.stream(includeValues)
                .map(this::parseInclude)
                .collect(Collectors.toUnmodifiableSet());

        return new Includes(includes);
    }

    private Include parseInclude(String s) {
        try {
            return Include.valueOf(s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidIncludesParameterException(INCLUDE_NAME, s, "Value must be one of: 'highlight'");
        }
    }

    @Override
    public void enhance(UriComponentsBuilder builder, @Nullable MethodParameter parameter, @Nullable Object value) {
        Assert.notNull(builder, "UriComponentsBuilder must not be null");

        if (value == null) {
            return;
        }

        if (!(value instanceof Includes includes)) {
            return;
        }

        // Put the original 'includes' parameter back on the uri.
        builder.replaceQueryParam(INCLUDE_NAME, includes.getIncludes()
                .stream()
                .map(i -> i.toString().toLowerCase(Locale.ROOT))
                .toList()
        );
    }
}
