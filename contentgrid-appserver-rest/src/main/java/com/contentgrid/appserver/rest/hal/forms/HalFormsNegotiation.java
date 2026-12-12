package com.contentgrid.appserver.rest.hal.forms;

import java.util.Arrays;
import java.util.List;
import org.springframework.hateoas.MediaTypes;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.InvalidMimeTypeException;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.context.request.WebRequest;

/**
 * Decides whether the response to a request is rendered as HAL-FORMS.
 * <p>
 * Items and collections are rendered as plain HAL, HAL-FORMS or plain JSON depending on the request's {@code Accept}
 * header. Only the HAL-FORMS representation carries the policy-restricted item templates, so the template projection
 * and the representation validator both follow this selection.
 */
public final class HalFormsNegotiation {

    private HalFormsNegotiation() {

    }

    /**
     * @return whether the response representation is negotiated as HAL-FORMS
     */
    public static boolean isHalForms(WebRequest request) {
        for (var acceptableType : acceptableTypes(request.getHeaderValues(HttpHeaders.ACCEPT))) {
            // The order mirrors the message converters: plain HAL, HAL-FORMS, then plain JSON. A wildcard range
            // matches the first one, which is why '*' negotiates plain HAL.
            if (acceptableType.isCompatibleWith(MediaTypes.HAL_JSON)) {
                return false;
            }
            if (acceptableType.isCompatibleWith(MediaTypes.HAL_FORMS_JSON)) {
                return true;
            }
            if (acceptableType.isCompatibleWith(MediaType.APPLICATION_JSON)) {
                return false;
            }
        }
        return false;
    }

    private static List<MediaType> acceptableTypes(String[] acceptHeaders) {
        if (acceptHeaders == null || acceptHeaders.length == 0) {
            return List.of(MediaType.ALL);
        }
        try {
            var mediaTypes = MediaType.parseMediaTypes(Arrays.asList(acceptHeaders));
            MimeTypeUtils.sortBySpecificity(mediaTypes);
            return mediaTypes.isEmpty() ? List.of(MediaType.ALL) : mediaTypes;
        } catch (InvalidMimeTypeException ex) {
            return List.of();
        }
    }
}
