package com.contentgrid.appserver.rest.entity.util;

import com.contentgrid.appserver.domain.ContentApi.Content;
import com.contentgrid.appserver.rest.exception.UnsatisfiableRangeHttpException;
import java.util.List;
import lombok.experimental.UtilityClass;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@UtilityClass
public class ContentRangeUtil {

    public List<HttpRange> parseRanges(HttpHeaders httpHeaders) {
        if(!httpHeaders.containsHeader(HttpHeaders.RANGE)) {
            return List.of();
        }
        try {
            var ranges = httpHeaders.getRange();
            if(ranges.isEmpty()) {
                // As per https://datatracker.ietf.org/doc/html/rfc9110#section-14.1.1; at least one range specifier is required
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one range specifier is required");
            }
            return ranges;
        } catch(IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Can not parse Range header", e);
        }
    }

    public Resource toResource(Content content, List<HttpRange> ranges) {
        if(ranges.isEmpty()) {
            return new ContentResource(content);
        }

        var start = ranges.stream()
                .mapToLong(r -> r.getRangeStart(content.getLength()))
                .min()
                .orElseThrow();
        var end = ranges.stream()
                .mapToLong(r -> r.getRangeEnd(content.getLength()))
                .max()
                .orElseThrow();

        if(start >= content.getLength()) {
            throw new UnsatisfiableRangeHttpException(content.getLength());
        }

        return new ContentResource(content.withByteRange(start, end));
    }

    public Resource toResource(Content content, HttpHeaders httpHeaders) {
        return toResource(content, parseRanges(httpHeaders));
    }
}
