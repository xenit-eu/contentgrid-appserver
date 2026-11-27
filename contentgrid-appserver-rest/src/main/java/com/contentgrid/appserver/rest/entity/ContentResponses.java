package com.contentgrid.appserver.rest.entity;

import com.contentgrid.appserver.domain.ContentApi.Content;
import com.contentgrid.appserver.rest.exception.UnsatisfiableRangeHttpException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import lombok.EqualsAndHashCode;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.server.ResponseStatusException;

/**
 * Builds the HTTP responses that serve the bytes of a {@link Content} object.
 * <p>
 * Both the current content and the content of a historical revision are served with the same MIME type, filename and
 * byte-range behaviour; only the current content carries an ETag. Callers must have selected (and authorized) the
 * content before using this class.
 */
final class ContentResponses {

    private ContentResponses() {
    }

    static List<HttpRange> parseRanges(HttpHeaders httpHeaders) {
        if (!httpHeaders.containsHeader(HttpHeaders.RANGE)) {
            return List.of();
        }
        try {
            var ranges = httpHeaders.getRange();
            if (ranges.isEmpty()) {
                // As per https://datatracker.ietf.org/doc/html/rfc9110#section-14.1.1; at least one range specifier is required
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one range specifier is required");
            }
            return ranges;
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Can not parse Range header", e);
        }
    }

    /**
     * @param content the content to serve
     * @param ranges the requested byte ranges, empty to serve the whole content
     * @param eTag the entity tag of the content, or {@code null} when the content has none to advertise
     */
    static ResponseEntity<Resource> toResponse(Content content, List<HttpRange> ranges, @Nullable String eTag) {
        var resource = toResource(content, ranges);

        // Content-Type
        var contentType = MediaType.parseMediaType(content.getMimeType());

        // Content-Disposition
        var contentDispositionBuilder = ContentDisposition.attachment();
        if (content.getFilename() != null) {
            contentDispositionBuilder.filename(content.getFilename(), StandardCharsets.UTF_8);
        }
        var contentDisposition = contentDispositionBuilder.build();

        var builder = ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString());

        if (eTag != null) {
            builder = builder.eTag(eTag);
        }

        return builder.body(resource);
    }

    private static Resource toResource(Content content, List<HttpRange> ranges) {
        if (ranges.isEmpty()) {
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

        if (start >= content.getLength()) {
            throw new UnsatisfiableRangeHttpException(content.getLength());
        }

        return new ContentResource(content.withByteRange(start, end));
    }

    /**
     * Copies the status and headers of a response, but replaces the body with an empty stream of the same length.
     */
    static ResponseEntity<Resource> withoutBody(ResponseEntity<Resource> response) {
        return ResponseEntity.status(response.getStatusCode())
                .headers(response.getHeaders())
                .body(new EmptyContentResourceProxy(Objects.requireNonNull(response.getBody())));
    }

    @EqualsAndHashCode(callSuper = false)
    private static class ContentResource extends AbstractResource {
        @NonNull
        private final Content content;

        public ContentResource(Content content) {
            this.content = content;
        }

        @Override
        public long contentLength() {
            return content.getLength();
        }

        @Override
        public String getDescription() {
            return content.getDescription();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return content.getInputStream();
        }

        @Override
        public boolean exists() {
            return true;
        }
    }

    @RequiredArgsConstructor
    private static class EmptyContentResourceProxy implements Resource {
        @Delegate(types = Resource.class, excludes = InputStreamSource.class)
        @NonNull
        private final Resource delegate;

        @Override
        public InputStream getInputStream() throws IOException {
            return new ZeroInputStream(delegate.contentLength());
        }

        /**
         * InputStream that emulates the same length as the original content object, but filled with NUL-bytes instead of
         * the actual file contents.
         * <p>
         * We can't use {@link InputStream#nullInputStream()} instead, because that is a stream with a length of 0 bytes,
         * which doesn't match the size of the original input stream closely enough to make Content-Length and byte-ranges work properly
         */
        @RequiredArgsConstructor
        private static class ZeroInputStream extends InputStream {
            private final long size;
            private long currentPosition = 0;

            @Override
            public int read() {
                if(currentPosition < size) {
                    currentPosition++;
                    return 0;
                }
                return -1;
            }

            @Override
            public int available() {
                return (int)Math.min(Integer.MAX_VALUE, size - currentPosition);
            }

            @Override
            public int read(byte[] b, int off, int len) {
                Objects.checkFromIndexSize(off, len, b.length);
                if(currentPosition >= size) {
                    return -1;
                }
                var skipped = (int)skip(len);
                for(int i = off; i<skipped;i++)
                    b[i] = 0;
                return skipped;
            }

            @Override
            public long skip(long n) {
                if(n<=0) {
                    return 0;
                }
                var toSkip = Math.min(n, available());
                currentPosition+=toSkip;
                return toSkip;
            }
        }
    }
}
