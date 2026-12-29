package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.domain.EntityHighlight;
import com.contentgrid.appserver.domain.HighlightProperty;
import com.contentgrid.appserver.domain.HighlightProperty.AttributeProperty;
import com.contentgrid.appserver.domain.HighlightProperty.ContentProperty;
import com.contentgrid.appserver.domain.HighlightProperty.RelationProperty;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.RepresentationModel;
import org.springframework.hateoas.server.core.EmbeddedWrapper;
import org.springframework.hateoas.server.core.EmbeddedWrappers;

@Getter
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class HighlightRepresentationModel extends RepresentationModel<HighlightRepresentationModel> {

    @JsonProperty("search_param")
    private final String searchParam;

    private final Property property;

    private final boolean truncated;

    @JsonIgnore
    private final List<MatchContextRepresentationModel> contexts;

    @JsonUnwrapped
    @JsonProperty
    public CollectionModel<EmbeddedWrapper> getEmbeddeds() {
        var embeddedWrappers = new EmbeddedWrappers(true);

        return new CollectionModel<>(List.of(
                embeddedWrappers.wrap(contexts, ContentGridLinkRelations.MATCH_CONTEXT)
        )) {

            /**
             * Overriding this to make sure that the marker link added to signal the need for curie-ing is added to the
             * outer representation model.
             * <p>
             * Copied from {@code org.springframework.hateoas.mediatype.hal.HalModelBuilder.HalRepresentationModel}
             *
             * @see <a href=https://github.com/spring-projects/spring-hateoas/commit/08bc96493e074f345566522216594df48db380a9>https://github.com/spring-projects/spring-hateoas/commit/08bc96493e074f345566522216594df48db380a9</a>
             */
            @Override
            public CollectionModel<EmbeddedWrapper> add(Link link) {
                HighlightRepresentationModel.this.add(link);
                return this;
            }
        };
    }

    public static HighlightRepresentationModel from(EntityHighlight highlight,
            LinkFactoryProvider linkFactoryProvider) {
        return new HighlightRepresentationModel(
                highlight.searchParam().getValue(),
                Property.from(highlight.property()),
                highlight.truncated(),
                highlight.contexts().stream()
                        .map(c -> MatchContextRepresentationModel.from(c, linkFactoryProvider))
                        .toList()
        );
    }

    /**
     * The spec's property object; {@code property} describes the matched property of the related entity for a
     * relation, or the matched sub-attribute for a composite attribute.
     */
    public record Property(
            String type,
            String name,
            @JsonInclude(JsonInclude.Include.NON_NULL) Property property
    ) {

        static Property from(HighlightProperty property) {
            return switch (property) {
                case AttributeProperty attribute -> new Property("attribute", attribute.name().getValue(),
                        attribute.property() == null ? null : from(attribute.property()));
                case ContentProperty content -> new Property("content", content.name().getValue(), null);
                case RelationProperty relation ->
                        new Property("relation", relation.name().getValue(), from(relation.property()));
            };
        }
    }
}
