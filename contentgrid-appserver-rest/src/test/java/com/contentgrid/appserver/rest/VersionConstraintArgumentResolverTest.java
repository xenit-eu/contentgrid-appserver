package com.contentgrid.appserver.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.rest.hal.forms.HalFormsEntityTag;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;

class VersionConstraintArgumentResolverTest {

    private static final VersionConstraintArgumentResolver RESOLVER = new VersionConstraintArgumentResolver();

    private static final ETag HAL_FORMS_TAG = HalFormsEntityTag.create("abc", Set.of("default", "add-members"));

    public static Stream<Arguments> versions() {
        return Stream.of(
                Arguments.of("\"abc\"", Version.exactly("abc"), true),
                Arguments.of("\"abc\"", Version.unspecified(), false),
                Arguments.of("\"abc\"", Version.nonExisting(), false),
                Arguments.of("\"def\"", Version.exactly("abc"), false),
                Arguments.of("\"def\", \"abc\"", Version.exactly("abc"), true),
                Arguments.of("*", Version.exactly("abc"), true),
                Arguments.of("*", Version.unspecified(), true),
                Arguments.of("*", Version.nonExisting(), false)
        );
    }

    public static Stream<Arguments> weakVersions() {
        return Stream.of(
                Arguments.of("W/\"abc\"", Version.exactly("abc"), true),
                Arguments.of("W/\"abc\"", Version.unspecified(), false),
                Arguments.of("W/\"abc\"", Version.nonExisting(), false),
                Arguments.of("W/\"def\"", Version.exactly("abc"), false),
                Arguments.of("W/\"def\", W/\"abc\"", Version.exactly("abc"), true)
        );
    }

    private static ServletWebRequest createRequest(HttpHeaders headers) {
        return new ServletWebRequest(MockMvcRequestBuilders.get("/")
                .headers(headers)
                .buildRequest(null));
    }

    private static ServletWebRequest createRequest(String name, String headerValue) {
        var headers = new HttpHeaders();
        headers.set(name, headerValue);
        return createRequest(headers);
    }

    public static Stream<String> invalidHeaderValues() {
        return Stream.of(
                "abc",
                "\"abc",
                "W/abc",
                "W/\"abc"
        );
    }

    @ParameterizedTest
    @MethodSource("versions")
    void ifMatch(String headerValue, Version version, boolean shouldMatch) {
        var request = createRequest("If-Match", headerValue);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(version)).isEqualTo(shouldMatch);
    }

    @ParameterizedTest
    @MethodSource("weakVersions")
    void ifMatchWeak(String headerValue, Version version, boolean shouldMatch) {
        // If-Match never considers weak versions to equal
        ifMatch(headerValue, version, false);
    }

    @ParameterizedTest
    @MethodSource({"versions", "weakVersions"})
    void ifNoneMatch(String headerValue, Version version, boolean shouldMatch) {
        var request = createRequest("If-None-Match", headerValue);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(version)).isEqualTo(!shouldMatch);
    }

    @ParameterizedTest
    @MethodSource
    void invalidHeaderValues(String headerValue) {
        var ifMatchRequest = createRequest("If-Match", headerValue);

        assertThatThrownBy(() -> RESOLVER.resolveArgument(null, null, ifMatchRequest, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(400);
                });

        var ifNoneMatchRequest = createRequest("If-None-Match", headerValue);

        assertThatThrownBy(() -> RESOLVER.resolveArgument(null, null, ifNoneMatchRequest, null))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode().value()).isEqualTo(400);
                });

    }

    public static Stream<Arguments> combinations() {
        return Stream.of(
                Arguments.of("\"abc\"", "\"def\"", Version.exactly("abc"), true),
                Arguments.of("\"abc\"", "\"def\"", Version.unspecified(), false),
                Arguments.of("\"abc\"", "\"def\"", Version.nonExisting(), false),
                Arguments.of("\"abc\"", "\"abc\"", Version.exactly("abc"), false),
                Arguments.of("*", "\"abc\"", Version.exactly("abc"), false),
                Arguments.of("*", "\"abc\"", Version.exactly("def"), true),
                Arguments.of("*", "\"abc\"", Version.unspecified(), true),
                Arguments.of("*", "\"abc\"", Version.nonExisting(), false),
                Arguments.of("\"abc\"", "*", Version.exactly("abc"), false),
                Arguments.of("\"abc\"", "*", Version.exactly("def"), false),
                Arguments.of("\"abc\"", "*", Version.unspecified(), false),
                Arguments.of("\"abc\"", "*", Version.nonExisting(), false)
        );
    }

    @ParameterizedTest
    @MethodSource
    void combinations(
            String ifMatch,
            String ifNoneMatch,
            Version version,
            boolean shouldMatch
    ) {
        var headers = new HttpHeaders();
        headers.set("If-Match", ifMatch);
        headers.set("If-None-Match", ifNoneMatch);
        var request = createRequest(headers);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(version)).isEqualTo(shouldMatch);
    }

    public static Stream<Arguments> halFormsRepresentationTags() {
        return Stream.of(
                // The representation tag carries the version, so a write can use the tag it read as If-Match
                Arguments.of(HAL_FORMS_TAG.toString(), Version.exactly("abc"), true),
                Arguments.of(HAL_FORMS_TAG.toString(), Version.exactly("def"), false),
                Arguments.of(HAL_FORMS_TAG.toString(), Version.unspecified(), false),
                Arguments.of(HAL_FORMS_TAG.toString(), Version.nonExisting(), false)
        );
    }

    @ParameterizedTest
    @MethodSource("halFormsRepresentationTags")
    void ifMatchHalFormsRepresentationTag(String headerValue, Version version, boolean shouldMatch) {
        var request = createRequest("If-Match", headerValue);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(version)).isEqualTo(shouldMatch);
    }

    @Test
    void ifMatchWeakHalFormsRepresentationTag() {
        // If-Match requires a strong validator, so a weak variant of the representation tag never matches
        var request = createRequest("If-Match", "W/" + HAL_FORMS_TAG);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(Version.exactly("abc"))).isFalse();
    }

    public static Stream<Arguments> halFormsRepresentationTagsInIfNoneMatch() {
        return Stream.of(
                // A representation tag describes the rendered forms, not a row version, so it never forbids one:
                // whether it still matches the current representation is decided against the representation tag.
                Arguments.of(HAL_FORMS_TAG.toString(), Version.exactly("abc")),
                Arguments.of(HAL_FORMS_TAG.toString(), Version.exactly("def")),
                Arguments.of(HAL_FORMS_TAG.toString(), Version.unspecified()),
                Arguments.of("W/" + HAL_FORMS_TAG, Version.exactly("abc"))
        );
    }

    @ParameterizedTest
    @MethodSource("halFormsRepresentationTagsInIfNoneMatch")
    void ifNoneMatchHalFormsRepresentationTag(String headerValue, Version version) {
        var request = createRequest("If-None-Match", headerValue);

        var versionConstraint = RESOLVER.resolveArgument(null, null, request, null);

        assertThat(versionConstraint).isNotNull();
        assertThat(versionConstraint.isSatisfiedBy(version)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // no digest segment
            "\"cg-hf1.YWJj\"",
            // digest is not a base64url encoded SHA-256
            "\"cg-hf1.YWJj.not-a-digest\"",
            // version segment is not base64url
            "\"cg-hf1.***.***\""
    })
    void malformedHalFormsRepresentationTag(String headerValue) {
        var ifMatchRequest = createRequest("If-Match", headerValue);

        var ifMatch = RESOLVER.resolveArgument(null, null, ifMatchRequest, null);

        // An unusable tag is an opaque version token, so a write with a stale one is a 412
        assertThat(ifMatch.isSatisfiedBy(Version.exactly("abc"))).isFalse();

        var ifNoneMatchRequest = createRequest("If-None-Match", headerValue);

        var ifNoneMatch = RESOLVER.resolveArgument(null, null, ifNoneMatchRequest, null);

        // It is not recognized as a representation validator, so it cannot forbid the row version
        assertThat(ifNoneMatch.isSatisfiedBy(Version.exactly("abc"))).isTrue();
    }
}