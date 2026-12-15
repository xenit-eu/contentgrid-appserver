package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.query.engine.api.data.MatchContext;
import com.contentgrid.appserver.rest.hal.links.ContentGridLinkRelations;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.springframework.hateoas.RepresentationModel;

@Getter
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MatchContextRepresentationModel extends RepresentationModel<MatchContextRepresentationModel> {

    private final String context;

    @JsonProperty("context_start")
    private final int contextStart;

    // Omit context_end when the context runs to the end of the value
    @JsonProperty("context_end")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final Integer contextEnd;

    private final List<HighlightRange> highlights;

    public record HighlightRange(int start, int end) {
    }

    public static MatchContextRepresentationModel from(MatchContext matchContext,
            LinkFactoryProvider linkFactoryProvider) {
        var model = new MatchContextRepresentationModel(
                matchContext.context(),
                matchContext.contextStart(),
                matchContext.contextEnd(),
                matchContext.highlights().stream()
                        .map(r -> new HighlightRange(r.start(), r.end()))
                        .toList()
        );
        if (matchContext.contextItem() != null) {
            model.add(linkFactoryProvider.toItem(matchContext.contextItem())
                    .withRel(ContentGridLinkRelations.CONTEXT_ITEM));
        }
        return model;
    }
}
