package com.contentgrid.appserver.rest.hal.forms;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.NonNull;
import org.springframework.http.ETag;

/**
 * Validator for a HAL-FORMS item representation whose templates depend on the caller's policy.
 * <p>
 * The tag namespaces the entity version with a digest of the template keys that were rendered, so a changed set of
 * visible templates invalidates a cached representation even when the row itself did not change. The embedded version
 * keeps the tag usable as a write precondition: a client that read the forms can repeat its tag as {@code If-Match}.
 * <p>
 * Format: {@code cg-hf1.<base64url version>.<base64url SHA-256 of the sorted, length-framed template keys>}, both
 * segments without padding.
 */
public final class HalFormsEntityTag {

    private static final String PREFIX = "cg-hf1.";
    private static final char SEGMENT_SEPARATOR = '.';
    private static final int DIGEST_LENGTH = 32;

    private HalFormsEntityTag() {

    }

    /**
     * @param rawVersion the entity version, as it appears in the version-only tag
     * @param visibleTemplateKeys the keys of the templates that are part of the rendered representation
     * @return a strong entity tag
     */
    public static ETag create(@NonNull String rawVersion, @NonNull Set<String> visibleTemplateKeys) {
        var version = encode(rawVersion.getBytes(StandardCharsets.UTF_8));
        var templates = encode(digest(visibleTemplateKeys));
        return new ETag(PREFIX + version + SEGMENT_SEPARATOR + templates, false);
    }

    /**
     * Recovers the entity version this tag was created for.
     *
     * @param unquotedTag the tag value of an {@link ETag}, without the quotes
     * @return the entity version, or empty when the tag is not a well-formed HAL-FORMS representation tag
     */
    public static Optional<String> versionFromTag(@NonNull String unquotedTag) {
        if (!unquotedTag.startsWith(PREFIX)) {
            return Optional.empty();
        }
        var segments = unquotedTag.substring(PREFIX.length()).split("\\.", -1);
        if (segments.length != 2) {
            return Optional.empty();
        }

        var version = decode(segments[0]).filter(bytes -> bytes.length > 0);
        var templates = decode(segments[1]).filter(bytes -> bytes.length == DIGEST_LENGTH);
        if (version.isEmpty() || templates.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new String(version.get(), StandardCharsets.UTF_8));
    }

    private static byte[] digest(Set<String> visibleTemplateKeys) {
        var messageDigest = sha256();
        // Length framing keeps a key that contains the separator from colliding with a different key set
        for (var key : new TreeSet<>(visibleTemplateKeys)) {
            var keyBytes = key.getBytes(StandardCharsets.UTF_8);
            messageDigest.update(ByteBuffer.allocate(Integer.BYTES).putInt(keyBytes.length).array());
            messageDigest.update(keyBytes);
        }
        return messageDigest.digest();
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static Optional<byte[]> decode(String segment) {
        try {
            return Optional.of(Base64.getUrlDecoder().decode(segment));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
