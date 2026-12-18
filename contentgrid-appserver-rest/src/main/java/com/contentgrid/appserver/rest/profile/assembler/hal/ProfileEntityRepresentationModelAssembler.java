package com.contentgrid.appserver.rest.profile.assembler.hal;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import com.contentgrid.appserver.rest.entity.EntityRestController;
import com.contentgrid.appserver.rest.hal.forms.HalFormsTemplate;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider.CollectionParameters;
import com.contentgrid.hateoas.spring.server.RepresentationModelContextAssembler;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.hateoas.Link;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProfileEntityRepresentationModelAssembler implements RepresentationModelContextAssembler<Entity, ProfileEntityRepresentationModel, AppContext> {

    private final RepresentationModelContextAssembler<Attribute, ProfileAttributeRepresentationModel, EntityContext> attributeAssembler;
    private final RepresentationModelContextAssembler<Relation, ProfileRelationRepresentationModel, EntityContext> relationAssembler;
    private final RepresentationModelContextAssembler<SearchFilter, ProfileSearchParamRepresentationModel, EntityContext> searchParamAssembler;

    @Override
    public ProfileEntityRepresentationModel toModel(Entity entity, AppContext context) {
        var translation = entity.getTranslations(context.userLocales());
        var entityContext = context.withEntity(entity.getName());
        var result = ProfileEntityRepresentationModel.builder()
                .name(entity.getName().getValue())
                .title(translation.getSingularName())
                .description(translation.getDescription())
                .attributes(attributeAssembler.toCollectionModel(entity.getAllAttributes(), entityContext))
                .relations(relationAssembler.toCollectionModel(context.application().getRelationsForSourceEntity(entity), entityContext))
                .searchParams(searchParamAssembler.toCollectionModel(entity.getSearchFilters(), entityContext))
                .build();
        var collectionLink = context.linkFactoryProvider().toCollection(entity.getName(), CollectionParameters.defaults())
                .withRel(IanaLinkRelations.DESCRIBES)
                .withName(IanaLinkRelations.COLLECTION_VALUE);

        // Add links
        result.add(context.linkFactoryProvider().toProfile(entity.getName()).withSelfRel())
                .add(collectionLink)
                .add(getEntityItemLink(entity, context));

        // Add default template
        result.addTemplate(HalFormsTemplate.builder()
                .httpMethod(HttpMethod.HEAD)
                .target(collectionLink.getHref())
                .build());

        // Add search and create templates
        result.addTemplate(context.templateGenerator().generateSearchTemplate(entity.getName()))
                .addTemplate(context.templateGenerator().generateCreateTemplate(entity.getName()));
        return result;
    }

    private Link getEntityItemLink(Entity entity, AppContext context) {
        return linkTo(methodOn(EntityRestController.class)
                .getEntity(context.application(), entity.getPathSegment(), null, null, null, null, null, null))
                .withRel(IanaLinkRelations.DESCRIBES)
                .withName(IanaLinkRelations.ITEM_VALUE)
                .withTitle(entity.getTranslations(context.userLocales()).getSingularName());
    }

}
