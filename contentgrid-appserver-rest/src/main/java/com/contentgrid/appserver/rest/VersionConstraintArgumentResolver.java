package com.contentgrid.appserver.rest;

import com.contentgrid.appserver.domain.values.version.ExactlyVersion;
import com.contentgrid.appserver.domain.values.version.NonExistingVersion;
import com.contentgrid.appserver.domain.values.version.UnspecifiedVersion;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.domain.values.version.VersionConstraint;
import com.contentgrid.appserver.rest.hal.forms.HalFormsEntityTag;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;

/**
 * Resolves ETags from If-Match/If-None-Match headers to {@link VersionConstraint} objects
 */
@Component
public class VersionConstraintArgumentResolver implements HandlerMethodArgumentResolver, Converter<Version, ETag> {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return VersionConstraint.class == parameter.getParameterType();
    }

    @Override
    public VersionConstraint resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {

        return new ConstrainedVersion(acceptableVersions(webRequest), forbiddenVersions(webRequest));
    }

    /**
     * Resolves only the strong {@code If-Match} preconditions of a request.
     * <p>
     * A retrieval that compares its representation validator separately must not let the {@code If-None-Match} tags
     * forbid the row version: for a retrieval they decide between a 304 and a fresh representation, never a 412.
     */
    public VersionConstraint resolveIfMatch(WebRequest webRequest) {
        return new ConstrainedVersion(acceptableVersions(webRequest), List.of());
    }

    private List<VersionConstraint> acceptableVersions(WebRequest webRequest) {
        var matching = createEtags(webRequest.getHeaderValues(HttpHeaders.IF_MATCH))
                .map(this::toMatchingVersion) // Strong comparison per RFC 9110 13.1.1
                .toList();

        // If there is no If-Match constraint, any version is okay
        return matching.isEmpty() ? List.of(VersionConstraint.ANY) : matching;
    }

    private List<VersionConstraint> forbiddenVersions(WebRequest webRequest) {
        return createEtags(webRequest.getHeaderValues(HttpHeaders.IF_NONE_MATCH))
                .map(this::toNotMatchingVersion) // Weak comparison per RFC 9110 13.1.2
                .flatMap(Optional::stream)
                .toList();
    }

    private VersionConstraint toMatchingVersion(ETag eTag) {
        if (eTag.isWildcard()) {
            return Version.unspecified();
        }
        if (eTag.weak()) {
            // Weak etag used under strong comparison; they should never match anything.
            // -> No acceptable version, all versions are forbidden
            return new ConstrainedVersion(List.of(), List.of(VersionConstraint.ANY));
        }
        // A HAL-FORMS representation tag namespaces the version, so writing the tag that was read stays valid
        return Version.exactly(HalFormsEntityTag.versionFromTag(eTag.tag()).orElseGet(eTag::tag));
    }

    private Optional<VersionConstraint> toNotMatchingVersion(ETag eTag) {
        if (eTag.isWildcard()) {
            return Optional.of(Version.unspecified());
        }
        if (HalFormsEntityTag.versionFromTag(eTag.tag()).isPresent()) {
            // A representation tag describes the rendered templates, not the row version. Whether it still matches
            // the representation is decided against the response tag; it must not forbid the row version here.
            return Optional.empty();
        }
        // Note that under weak comparison, a strong and a weak etag with the same tag value are still a match
        return Optional.of(Version.exactly(eTag.tag()));
    }

    private Stream<ETag> createEtags(String[] headers) {
        if (headers == null) {
            return Stream.empty();
        }
        return Arrays.stream(headers)
                .flatMap(header -> {
                    var parsed = ETag.parse(header);
                    if(StringUtils.hasText(header) && parsed.isEmpty()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ETag in header");
                    }

                    return parsed.stream();
                });
    }

    @Override
    public ETag convert(@NonNull Version source) {
        return switch (source) {
            case UnspecifiedVersion ignored -> null;
            // For entities, *technically* speaking according to RFC 9110 (8.8.3.1), this should be a weak ETag
            // (because its based on the stored data,instead of on the exact output on the wire)
            // However, If-Match *requires* a strong ETag to function (Also according to RFC9110 13.1.1)
            // And since we don't serve partial content in response to range-requests on entity endpoints,
            // a not byte-for-byte identical response with the same ETag should not be a problem.
            case ExactlyVersion exactlyEntityVersion -> new ETag(exactlyEntityVersion.getVersion(), false);
            case NonExistingVersion ignored -> null;
        };
    }

    /**
     * Places a requirement on the entity version to be any of the acceptable versions, but none of the forbidden versions
     * <p>
     * This is primarily used for supplying the equivalent of HTTP If-Match/If-None-Match to the versioning
     * <p>
     * This is only used for requests to the query engine. It requires the entity to satisfy the constraints when
     * performing the operation, otherwise the request must be rejected.
     * It is never present in responses from the query engine.
     */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    public static final class ConstrainedVersion implements VersionConstraint {

        private final List<VersionConstraint> acceptableVersions;
        private final List<VersionConstraint> forbiddenVersions;

        @Override
        public boolean isSatisfiedBy(@NonNull Version otherVersion) {
            for (var version : forbiddenVersions) {
                if (version.isSatisfiedBy(otherVersion)) {
                    return false;
                }
            }
            for (var version : acceptableVersions) {
                if (version.isSatisfiedBy(otherVersion)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String toString() {
            var sb = new StringBuilder()
                    .append("is any of [");
            var hasAcceptable = false;

            for (var acceptableVersion : acceptableVersions) {
                if (hasAcceptable) {
                    sb.append(", ");
                }
                sb.append(acceptableVersion);
                hasAcceptable = true;
            }
            sb.append("]");

            var hasForbidden = false;
            for (var forbiddenVersion : forbiddenVersions) {
                if (!hasForbidden) {
                    sb.append(" and not any of [");
                } else {
                    sb.append(", ");
                }
                hasForbidden = true;
                sb.append(forbiddenVersion);
            }
            if (hasForbidden) {
                sb.append("]");
            }

            return sb.toString();
        }
    }
}
