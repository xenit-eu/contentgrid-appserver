package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.appserver.application.model.relations.ManyToManyRelation;
import com.contentgrid.appserver.application.model.relations.ManyToOneRelation;
import com.contentgrid.appserver.application.model.relations.OneToManyRelation;
import com.contentgrid.appserver.application.model.relations.Relation;
import com.contentgrid.appserver.application.model.relations.flags.HiddenEndpointFlag;
import com.contentgrid.appserver.rest.profile.assembler.BlueprintLinkRelations;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.CollectionModel;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProfileRelationRepresentationModelAssembler extends
        FilteredRepresentationModelContextAssembler<Relation, ProfileRelationRepresentationModel, AppContext> {

    @Override
    public ProfileRelationRepresentationModel toModel(Relation relation, AppContext context) {
        var sourceEndPoint = relation.getSourceEndPoint();
        if (sourceEndPoint.hasFlag(HiddenEndpointFlag.class)) {
            // ignore hidden endpoints
            return null;
        }

        var isManySourcePerTarget = relation instanceof ManyToOneRelation || relation instanceof ManyToManyRelation;
        var isManyTargetPerSource = relation instanceof OneToManyRelation || relation instanceof ManyToManyRelation;

        var translations = relation.getSourceEndPoint().getTranslations(context.userLocales());
        var relationModel = ProfileRelationRepresentationModel.builder()
                .name(sourceEndPoint.getName().getValue())
                .title(translations.getName())
                .description(translations.getDescription())
                .manySourcePerTarget(isManySourcePerTarget)
                .manyTargetPerSource(isManyTargetPerSource)
                .required(sourceEndPoint.isRequired())
                .build();

        relationModel.add(
                context.linkFactoryProvider().toProfile(relation.getTargetEndPoint().getEntity())
                        .withRel(BlueprintLinkRelations.TARGET_ENTITY)
                        .withName(null)
        );

        return relationModel;
    }

    @Override
    public CollectionModel<ProfileRelationRepresentationModel> toCollectionModel(Iterable<? extends Relation> entities,
            AppContext context) {
        return super.toCollectionModel(entities, context).withFallbackType(ProfileRelationRepresentationModel.class);
    }
}
