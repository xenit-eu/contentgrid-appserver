package com.contentgrid.appserver.application.model.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.appserver.application.model.links.LinkIdentity.NamedLink;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class LinkIdentityTest {

    // Positive tests
    @Test
    void namedLinkTest() {
        var namedLink = new NamedLink(URI.create("https://example.com/rels/lookup"), "actualValidLinkName");
        assertThat(namedLink)
                .hasFieldOrPropertyWithValue("rel", URI.create("https://example.com/rels/lookup"))
                .hasFieldOrPropertyWithValue("name", "actualValidLinkName");
    }

    // Negative tests

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "actualInvalidLinkName/"})
    void namedLink_throws(String nameValue) {
        assertThatThrownBy(() -> new NamedLink(URI.create("https://example.com/rels/lookup/"), nameValue))
                .isInstanceOf(IllegalArgumentException.class);
    }



}
