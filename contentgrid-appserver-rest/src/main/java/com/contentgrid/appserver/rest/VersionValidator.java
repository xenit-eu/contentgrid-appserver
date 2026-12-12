package com.contentgrid.appserver.rest;

import com.contentgrid.appserver.domain.values.exception.UnsatisfiedVersionException;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.domain.values.version.VersionConstraint;
import java.util.Arrays;
import java.util.Optional;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.ConversionService;
import org.springframework.http.ETag;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.WebRequest;

@Component
@RequiredArgsConstructor
public class VersionValidator {

    @NonNull
    private final ConversionService conversionService;

    /**
     * Checks whether the requested entity's version matches the versionConstraint.
     * Returns true when it matches, false when the entity is newer. This will also
     * set the webRequest's HTTP response status to 304 and 200, respectively.
     * <p>
     * May throw an {@link UnsatisfiedVersionException} when the response is 412 Precondition Failed.
     *
     * @param webRequest The http request and response.
     * @param versionConstraint The constraint to be satisfied.
     * @param version The actual version.
     * @return whether the entity's version is unchanged
     * and response is 304 Not Modified
     * @throws UnsatisfiedVersionException If the response should be 412 Precondition failed
     */
    public boolean checkVersion(@NonNull WebRequest webRequest, @NonNull VersionConstraint versionConstraint, @NonNull Version version)
            throws UnsatisfiedVersionException {
        var eTag = calculateETag(version);
        // First check not-modified for a 304 response before performing If-Match validation (with a 412 response)
        if (webRequest.checkNotModified(eTag)) {
            return true;
        }
        if (!versionConstraint.isSatisfiedBy(version)) {
            throw new UnsatisfiedVersionException(version, versionConstraint);
        }
        return false;
    }

    public String calculateETag(@NonNull Version version) {
        return Optional.ofNullable(conversionService.convert(version, ETag.class))
                .map(ETag::formattedTag)
                .orElse(null);
    }

    /**
     * Checks a retrieval whose representation carries its own validator, as permission-dependent HAL-FORMS does.
     * <p>
     * {@code If-None-Match} is compared weakly with the representation tag instead of the row version, so a changed
     * set of visible templates revalidates even when the row did not change. {@code If-Match} still applies to the
     * row version through the constraint, which must only carry the strong preconditions of the request.
     *
     * @param webRequest The http request.
     * @param ifMatchConstraint The strong {@code If-Match} preconditions of the request.
     * @param version The actual row version.
     * @param representationTag The validator of the representation that is about to be written.
     * @return whether the response should be 304 Not Modified
     * @throws UnsatisfiedVersionException If the response should be 412 Precondition failed
     */
    public boolean checkRepresentationVersion(@NonNull WebRequest webRequest,
            @NonNull VersionConstraint ifMatchConstraint, @NonNull Version version, @NonNull ETag representationTag)
            throws UnsatisfiedVersionException {
        if (matchesIfNoneMatch(webRequest, representationTag)) {
            return true;
        }
        if (!ifMatchConstraint.isSatisfiedBy(version)) {
            throw new UnsatisfiedVersionException(version, ifMatchConstraint);
        }
        return false;
    }

    private static boolean matchesIfNoneMatch(WebRequest webRequest, ETag representationTag) {
        var ifNoneMatchHeaders = webRequest.getHeaderValues(HttpHeaders.IF_NONE_MATCH);
        if (ifNoneMatchHeaders == null) {
            return false;
        }
        return Arrays.stream(ifNoneMatchHeaders)
                .flatMap(header -> ETag.parse(header).stream())
                // Weak comparison: a weak and a strong tag with the same tag value are a match
                .anyMatch(requested -> requested.isWildcard() || requested.compare(representationTag, false));
    }
}
