package com.contentgrid.appserver.domain;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.attributes.Attribute;
import com.contentgrid.appserver.application.model.attributes.ContentAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute;
import com.contentgrid.appserver.application.model.attributes.SimpleAttribute.Type;
import com.contentgrid.appserver.application.model.exceptions.ApplicationModelException;
import com.contentgrid.appserver.application.model.links.EntityLink;
import com.contentgrid.appserver.application.model.links.LinkIdentity;
import com.contentgrid.appserver.application.model.links.StoredEntityLink;
import com.contentgrid.appserver.application.model.links.UriTemplateDefinition;
import com.contentgrid.appserver.application.model.links.UriTemplateDefinition.AutomationUriTemplateDefinition;
import com.contentgrid.appserver.application.model.links.UriTemplateDefinition.EntityLinkSubstitutionVariables;
import com.contentgrid.appserver.application.model.propertypath.AttributePath;
import com.contentgrid.appserver.application.model.propertypath.CompositeRelationPath;
import com.contentgrid.appserver.application.model.propertypath.InvalidPropertyPathException;
import com.contentgrid.appserver.application.model.propertypath.PropertyPath;
import com.contentgrid.appserver.application.model.propertypath.SimpleAttributePath;
import com.contentgrid.appserver.application.model.propertypath.SimpleRelationPath;
import com.contentgrid.appserver.application.model.values.EntityName;
import com.contentgrid.appserver.domain.StoredLinkValue.ContentValue;
import com.contentgrid.appserver.domain.StoredLinkValue.TextValue;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.content.ContentStoreResolver;
import com.contentgrid.appserver.domain.data.DataEntry;
import com.contentgrid.appserver.domain.data.DataEntry.PlainDataEntry;
import com.contentgrid.appserver.domain.data.EntityInstance;
import com.contentgrid.appserver.domain.data.EntityLinkData;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import com.contentgrid.appserver.domain.data.RelationTarget;
import com.contentgrid.appserver.domain.data.RequestInputData;
import com.contentgrid.appserver.domain.data.UsageTrackingRequestInputData;
import com.contentgrid.appserver.domain.data.mapper.AttributeAndRelationMapper;
import com.contentgrid.appserver.domain.data.mapper.AttributeDataToDataEntryMapper;
import com.contentgrid.appserver.domain.data.mapper.AttributeMapper;
import com.contentgrid.appserver.domain.data.mapper.AuditAttributeMapper;
import com.contentgrid.appserver.domain.data.mapper.AuditAttributeMapper.Mode;
import com.contentgrid.appserver.domain.data.mapper.ContentUploadAttributeMapper;
import com.contentgrid.appserver.domain.data.mapper.DataEntryToQueryEngineMapper;
import com.contentgrid.appserver.domain.data.mapper.FilterDataEntryMapper;
import com.contentgrid.appserver.domain.data.mapper.OptionalFlatMapAdaptingMapper;
import com.contentgrid.appserver.domain.data.mapper.RequestInputDataMapper;
import com.contentgrid.appserver.domain.data.mapper.RequestInputDataToDataEntryMapper;
import com.contentgrid.appserver.domain.data.mapper.SingleDataEntryToDataEntryMapper;
import com.contentgrid.appserver.domain.data.validation.AllowedValuesConstraintValidator;
import com.contentgrid.appserver.domain.data.validation.AttributeValidationDataMapper;
import com.contentgrid.appserver.domain.data.validation.ContentAttributeModificationValidator;
import com.contentgrid.appserver.domain.data.validation.NulByteValidator;
import com.contentgrid.appserver.domain.data.validation.RegexPatternConstraintValidator;
import com.contentgrid.appserver.domain.data.validation.RelationRequiredValidationDataMapper;
import com.contentgrid.appserver.domain.data.validation.RequiredAttributeConstraintValidator;
import com.contentgrid.appserver.domain.data.validation.TextSetValidator;
import com.contentgrid.appserver.domain.data.validation.ValidationExceptionCollector;
import com.contentgrid.appserver.domain.include.Include;
import com.contentgrid.appserver.domain.include.Includes;
import com.contentgrid.appserver.domain.paging.PageBasedPagination;
import com.contentgrid.appserver.domain.paging.ResultSlice;
import com.contentgrid.appserver.domain.paging.cursor.CursorCodec;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorSupport;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityIdentity;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.domain.values.LinkRequest;
import com.contentgrid.appserver.domain.values.RelationIdentity;
import com.contentgrid.appserver.domain.values.RelationRequest;
import com.contentgrid.appserver.domain.values.exception.LinkNotFoundException;
import com.contentgrid.appserver.domain.values.exception.UnsatisfiedVersionException;
import com.contentgrid.appserver.domain.values.version.Version;
import com.contentgrid.appserver.exception.InvalidSortParameterException.InvalidSortParameterNameException;
import com.contentgrid.appserver.query.engine.api.CreateEventConsumer;
import com.contentgrid.appserver.query.engine.api.DeleteEventConsumer;
import com.contentgrid.appserver.query.engine.api.LinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.QueryEngine;
import com.contentgrid.appserver.query.engine.api.UnlinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.UpdateEventConsumer;
import com.contentgrid.appserver.query.engine.api.data.AttributeData;
import com.contentgrid.appserver.query.engine.api.data.CompositeAttributeData;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.HighlightData;
import com.contentgrid.appserver.query.engine.api.data.OffsetData;
import com.contentgrid.appserver.query.engine.api.data.SimpleAttributeData;
import com.contentgrid.appserver.query.engine.api.data.SortData;
import com.contentgrid.appserver.query.engine.api.data.SortData.FieldSort;
import com.contentgrid.appserver.domain.values.exception.EntityIdNotFoundException;
import com.contentgrid.appserver.query.engine.api.exception.InvalidThunkExpressionException;
import com.contentgrid.appserver.query.engine.api.exception.QueryEngineException;
import com.contentgrid.hateoas.pagination.api.PaginationControls;
import com.contentgrid.thunx.predicates.model.LogicalOperation;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RequiredArgsConstructor
@Slf4j
public class DatamodelApiImpl implements DatamodelApi, EntityLinkApi {

    private final QueryEngine queryEngine;
    private final ContentStoreResolver contentStoreResolver;
    private final DomainEventDispatcher domainEventDispatcher;
    private final LinkUriProviderFactory linkUriProviderFactory;
    private final ConfigurationPropertiesFactory configurationPropertiesFactory;
    private final CursorCodec cursorCodec;
    private final Clock clock;

    private <T> RequestInputDataMapper<T> createInputDataMapper(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull AttributeAndRelationMapper<T, Optional<DataEntry>, T, Optional<DataEntry>> inputMapper,
            @NonNull AttributeAndRelationMapper<DataEntry, Optional<DataEntry>, DataEntry, Optional<DataEntry>> mapper,
            @NonNull AttributeMapper<Optional<DataEntry>, Optional<DataEntry>> auditMapper
    ) {
        var entity = application.getRequiredEntityByName(entityName);
        var relations = application.getRelationsForSourceEntity(entity);

        var queryEngineMapper = new OptionalFlatMapAdaptingMapper<>(AttributeAndRelationMapper.from(new DataEntryToQueryEngineMapper()));
        var contentStore = contentStoreResolver.resolve(application);

        var constraintValidatingMapper = new OptionalFlatMapAdaptingMapper<>(
                AttributeAndRelationMapper.from(
                        new AttributeValidationDataMapper(
                                new RequiredAttributeConstraintValidator(),
                                new AllowedValuesConstraintValidator(),
                                new RegexPatternConstraintValidator()
                        ),
                        new RelationRequiredValidationDataMapper()
                )
        ).andThen(new OptionalFlatMapAdaptingMapper<>(
                AttributeAndRelationMapper.from(
                        new AttributeValidationDataMapper(
                                List.of(new NulByteValidator(), new TextSetValidator())),
                        (relation, value) -> Optional.of(value)
                )
        ));
        var combinedMapper = inputMapper
                .andThen(new OptionalFlatMapAdaptingMapper<>(mapper))
                .andThen(auditMapper)
                // Validate constraints
                .andThen(constraintValidatingMapper)
                .andThen(new OptionalFlatMapAdaptingMapper<>(
                        AttributeAndRelationMapper.from(
                                new ContentUploadAttributeMapper(contentStore),
                                (rel, value) -> Optional.of(value)
                        )
                ))
                // Validate constraints again, because content upload modifies fields that are validated
                .andThen(constraintValidatingMapper)
                .andThen(queryEngineMapper);

        return new RequestInputDataMapper<>(
                entity.getAttributes(),
                relations,
                combinedMapper,
                combinedMapper
        );

    }

    private ResponseOutputDataMapper createOutputDataMapper(
            @NonNull Application application,
            @NonNull EntityName entityName
    ) {
        return new ResponseOutputDataMapper(
                application,
                entityName,
                linkUriProviderFactory.createLinkUriProvider(application),
                configurationPropertiesFactory.createConfigurationProperties(application),
                new AttributeDataToDataEntryMapper()
        );
    }

    @Override
    public ResultSlice findAll(@NonNull Application application, @NonNull Entity entity,
            @NonNull Map<String, List<String>> params, @NonNull EncodedCursorPagination pagination,
            @NonNull Includes includes,
            @NonNull AuthorizationContext authorizationContext
    )
            throws InvalidThunkExpressionException {

        var sort = pagination.getSort();
        var resolved = ThunkExpressionGenerator.resolve(application, entity, params);
        var filter = ThunkExpressionGenerator.conjunction(resolved);
        // Highlights over a relation show values of related entities, but only the predicate of this entity is checked.
        // This means data can leak from entities the user does not have access to.
        var highlighted = includes.contains(Include.HIGHLIGHT)
                ? resolved.stream().filter(ResolvedSearchParameter::highlightable).toList()
                : List.<ResolvedSearchParameter>of();
        var highlights = highlighted.stream()
                .map(p -> new HighlightData(p.name(), p.expression()))
                .toList();
        // Map filter names back to the search parameter used
        var highlightProperties = highlighted.stream()
                .collect(Collectors.toMap(ResolvedSearchParameter::name, p -> toHighlightProperty(p.attributePath())));

        var fullFilter = LogicalOperation.conjunction(
                filter,
                authorizationContext.predicate()
        );
        validateSortData(entity, sort);

        var offsetData = convertPaginationToOffset(pagination, entity.getName(), params);

        // Request one extra row, so we can see if it's present → there is a next page
        var page = new OffsetData(offsetData.getLimit() + 1, offsetData.getOffset());
        var result = queryEngine.findAll(application, entity, fullFilter, sort, page, highlights);
        var hasNext = result.getEntities().size() > offsetData.getLimit();

        PaginationControls controls = EncodedCursorSupport.makeControls(cursorCodec, pagination, entity.getName(),
                params, hasNext);

        // Get a total count of how many items match these params
        var count = calculateCount(() -> queryEngine.count(application, entity, fullFilter),
                offsetData, result.getEntities().size(), hasNext);

        var outputMapper = createOutputDataMapper(application, entity.getName());

        var pageEntities = result.getEntities()
                .subList(0, Math.min(offsetData.getLimit(), result.getEntities().size()));
        var entities = pageEntities.stream()
                .map(outputMapper::mapAttributes)
                .toList();

        var highlightResults = pageEntities.stream()
                .map(EntityData::getId)
                .filter(result.getHighlights()::containsKey)
                .collect(Collectors.toMap(
                        Function.identity(),
                        id -> result.getHighlights()
                                .get(id)
                                .stream()
                                .map(r -> new EntityHighlight(
                                        r.searchParam(),
                                        highlightProperties.get(r.searchParam()),
                                        r.truncated(),
                                        r.contexts())
                                )
                                .toList()
                ));

        return new ResultSlice(entities, controls, highlightResults, count);

    }

    private HighlightProperty toHighlightProperty(PropertyPath.ResolvesToAttribute path) {
        return switch (path) {
            case AttributePath attributePath -> toAttributeProperty(attributePath);
            case CompositeRelationPath.CompositeRelationPathToAttribute relationPath ->
                new HighlightProperty.RelationProperty(relationPath.getFirst(), toHighlightProperty(relationPath.getRest()));
        };
    }

    private HighlightProperty.AttributeProperty toAttributeProperty(AttributePath path) {
        var rest = path.getRest();
        return new HighlightProperty.AttributeProperty(path.getFirst(), rest == null ? null : toAttributeProperty(rest));
    }

    private OffsetData convertPaginationToOffset(@NonNull EncodedCursorPagination encodedPagination, EntityName entityName, Map<String, List<String>> params) {
        var pagination = (PageBasedPagination) cursorCodec.decodeCursor(encodedPagination.getCursorContext(), entityName, params);
        return new OffsetData(pagination.getSize(), pagination.getPage() * pagination.getSize());
    }

    private void validateSortData(Entity entity, SortData sortData) {
        for (FieldSort field : sortData.getSortedFields()) {
            var name = field.getName();
            entity.getSortableFieldByName(name).orElseThrow(() -> new InvalidSortParameterNameException(entity.getName(), name));
        }
    }

    private ItemCount calculateCount(Supplier<ItemCount> countSupplier, OffsetData offsetData, long size, boolean hasNext) {
        var hasPrevious = offsetData.getOffset() > 0;

        if (!hasNext && !(hasPrevious && size == 0L)) {
            // If this is exactly the last page with results: we know the exact size, no need for counting
            return ItemCount.exact(offsetData.getOffset() + size);
        }

        var result = countSupplier.get();

        if (hasNext) {
            // There has to be a next page, adjust count to have at least one item on the next page
            return result.orMinimally(offsetData.getOffset() + offsetData.getLimit() + 1L);
        } else {
            // There is no next page and there are also no results on this page (otherwise we returned exact result),
            // adjust count to have at most the amount on the previous page
            return result.orMaximally(offsetData.getOffset());
        }
    }

    @Override
    public Optional<InternalEntityInstance> findById(
            @NonNull Application application,
            @NonNull EntityRequest entityRequest,
            @NonNull AuthorizationContext authorizationContext
    ) {
        var outputMapper = createOutputDataMapper(application, entityRequest.getEntityName());
        return queryEngine.findById(application, entityRequest, authorizationContext.predicate())
                .map(outputMapper::mapAttributes);
    }

    @Override
    public InternalEntityInstance create(
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull RequestInputData requestData,
            @NonNull AuthorizationContext authorizationContext
    ) throws QueryEngineException, InvalidPropertyDataException {
        var inputMapper = createInputDataMapper(
                application,
                entityName,
                AttributeAndRelationMapper.from(new RequestInputDataToDataEntryMapper()),
                // All missing fields are regarded as null
                FilterDataEntryMapper.missingAsNull()
                        // Validate that content attribute is not partially set
                        .andThen(new OptionalFlatMapAdaptingMapper<>(
                                AttributeAndRelationMapper.from(
                                        new AttributeValidationDataMapper(new ContentAttributeModificationValidator(null)),
                                        (rel, data) -> Optional.of(data)
                                )
                        ))
                , new AuditAttributeMapper(Mode.CREATE, authorizationContext.user(), Instant.now(clock))
        );

        var usageTrackingRequestData = new UsageTrackingRequestInputData(requestData);

        var exceptionCollector = new ValidationExceptionCollector<>(InvalidPropertyDataException.class);
        var attributes = exceptionCollector.use(() -> inputMapper.mapAttributes(usageTrackingRequestData));
        var relations = exceptionCollector.use(() -> inputMapper.mapRelations(usageTrackingRequestData));
        exceptionCollector.rethrow();

        var unusedKeys = usageTrackingRequestData.getUnusedKeys();
        if(!unusedKeys.isEmpty()) {
            log.warn("Unused request keys: {}", unusedKeys);
        }

        var createData = EntityCreateData.builder()
                .entityName(entityName)
                .attributes(attributes)
                .relations(relations)
                .build();

        var outputMapper = createOutputDataMapper(application, entityName);

        CreateEventConsumer onCreate = new EventConsumerImpl(outputMapper);
        return outputMapper.mapAttributes(queryEngine.create(application, createData, authorizationContext.predicate(), onCreate));
    }


    @Override
    public InternalEntityInstance update(@NonNull Application application,
            @NonNull EntityInstance existingEntity, @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    )
            throws QueryEngineException, InvalidPropertyDataException {
        var inputMapper = createInputDataMapper(
                application,
                existingEntity.getIdentity().getEntityName(),
                AttributeAndRelationMapper.from(new RequestInputDataToDataEntryMapper()),
                // All missing fields are regarded as null
                FilterDataEntryMapper.missingAsNull()
                        // Validate that content attribute is not partially set
                        .andThen(new OptionalFlatMapAdaptingMapper<>(
                                AttributeAndRelationMapper.from(
                                        new AttributeValidationDataMapper(new ContentAttributeModificationValidator(existingEntity)),
                                        (rel, d) -> Optional.of(d)
                                )
                        )),
                new AuditAttributeMapper(Mode.UPDATE, authorizationContext.user(), Instant.now(clock))
        );

        var usageTrackingRequestData = new UsageTrackingRequestInputData(data);

        var entityData = new EntityData(existingEntity.getIdentity(),
                inputMapper.mapAttributes(usageTrackingRequestData));

        var unusedKeys = usageTrackingRequestData.getUnusedKeys();
        if(!unusedKeys.isEmpty()) {
            log.warn("Unused request keys: {}", unusedKeys);
        }

        var outputMapper = createOutputDataMapper(application, existingEntity.getIdentity().getEntityName());

        UpdateEventConsumer onUpdate = new EventConsumerImpl(outputMapper);
        var updateData = queryEngine.update(application, entityData, authorizationContext.predicate(), onUpdate);

        return outputMapper.mapAttributes(updateData.getUpdated());
    }

    @Override
    public InternalEntityInstance updatePartial(@NonNull Application application,
            @NonNull EntityInstance existingEntity,
            @NonNull RequestInputData data,
            @NonNull AuthorizationContext authorizationContext
    ) throws QueryEngineException, InvalidPropertyDataException {
        var inputMapper = createInputDataMapper(
                application,
                existingEntity.getIdentity().getEntityName(),
                AttributeAndRelationMapper.from(new RequestInputDataToDataEntryMapper()),
                // Missing fields are omitted, so they are not updated
                FilterDataEntryMapper.omitMissing()
                        // Validate that content attribute is not partially set
                        .andThen(new OptionalFlatMapAdaptingMapper<>(
                                AttributeAndRelationMapper.from(
                                        new AttributeValidationDataMapper(new ContentAttributeModificationValidator(existingEntity)),
                                        (rel, d) -> Optional.of(d)
                                )
                        )),
                new AuditAttributeMapper(Mode.UPDATE, authorizationContext.user(), Instant.now(clock))
        );

        var usageTrackingRequestData = new UsageTrackingRequestInputData(data);

        var entityData = new EntityData(existingEntity.getIdentity(),
                inputMapper.mapAttributes(usageTrackingRequestData));

        var unusedKeys = usageTrackingRequestData.getUnusedKeys();
        if(!unusedKeys.isEmpty()) {
            log.warn("Unused request keys: {}", unusedKeys);
        }

        var outputMapper = createOutputDataMapper(application, existingEntity.getIdentity().getEntityName());

        UpdateEventConsumer onUpdate = new EventConsumerImpl(outputMapper);
        var updateData = queryEngine.update(application, entityData, authorizationContext.predicate(), onUpdate);

        return outputMapper.mapAttributes(updateData.getUpdated());
    }

    @Override
    public InternalEntityInstance deleteEntity(@NonNull Application application, @NonNull EntityRequest entityRequest, @NonNull AuthorizationContext authorizationContext)
            throws EntityIdNotFoundException {
        var outputMapper = createOutputDataMapper(application, entityRequest.getEntityName());

        DeleteEventConsumer onDelete = new EventConsumerImpl(outputMapper);
        var deleted =  queryEngine.delete(application, entityRequest, authorizationContext.predicate(), onDelete)
                .orElseThrow(() -> new EntityIdNotFoundException(entityRequest));

        return outputMapper.mapAttributes(deleted);
    }

    @Override
    public boolean hasRelationTarget(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext) throws QueryEngineException {
        return queryEngine.isLinked(application, relationRequest, targetId, authorizationContext.predicate());
    }

    @Override
    public Optional<RelationTarget> findRelationTarget(@NonNull Application application, @NonNull RelationRequest relationRequest,
             @NonNull AuthorizationContext authorizationContext) throws QueryEngineException {
        var relation = application.getRequiredRelationForEntity(relationRequest.getEntityName(), relationRequest.getRelationName());
        return queryEngine.findTarget(application, relationRequest, authorizationContext.predicate())
                .map(entityIdAndVersion -> new RelationTarget(
                        RelationIdentity.forRelation(relationRequest.getEntityName(), relationRequest.getEntityId(), relationRequest.getRelationName())
                                .withVersion(entityIdAndVersion.version()),
                        EntityIdentity.forEntity(relation.getTargetEndPoint().getEntity(), entityIdAndVersion.entityId())
                ));
    }

    @Override
    public RelationTarget setRelation(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull EntityId targetId, @NonNull AuthorizationContext authorizationContext)
            throws QueryEngineException {
        var relation = application.getRequiredRelationForEntity(relationRequest.getEntityName(), relationRequest.getRelationName());
        var outputMapper = createOutputDataMapper(application, relationRequest.getEntityName());

        LinkEventConsumer onLink = new EventConsumerImpl(outputMapper);

        var entityIdAndVersion = queryEngine.setLink(application, relationRequest, targetId, authorizationContext.predicate(), onLink);
        return new RelationTarget(
                RelationIdentity.forRelation(relationRequest.getEntityName(), relationRequest.getEntityId(), relationRequest.getRelationName())
                        .withVersion(entityIdAndVersion.version()),
                EntityIdentity.forEntity(relation.getTargetEndPoint().getEntity(), entityIdAndVersion.entityId())
        );
    }

    @Override
    public void deleteRelation(@NonNull Application application, @NonNull RelationRequest relationRequest, @NonNull AuthorizationContext authorizationContext)
            throws QueryEngineException {
        var outputMapper = createOutputDataMapper(application, relationRequest.getEntityName());

        UnlinkEventConsumer onUnlink = new EventConsumerImpl(outputMapper);

        queryEngine.unsetLink(application, relationRequest, authorizationContext.predicate(), onUnlink);
    }

    @Override
    public void addRelationItems(@NonNull Application application, @NonNull RelationRequest relation, @NonNull Set<EntityId> targetIds, @NonNull AuthorizationContext authorizationContext)
            throws QueryEngineException {
        var outputMapper = createOutputDataMapper(application, relation.getEntityName());

        LinkEventConsumer onLink = new EventConsumerImpl(outputMapper);

        queryEngine.addLinks(
                application,
                relation,
                targetIds,
                authorizationContext.predicate(),
                onLink
        );
    }

    @Override
    public void removeRelationItems(@NonNull Application application, @NonNull RelationRequest relation, @NonNull Set<EntityId> targetIds, @NonNull AuthorizationContext authorizationContext)
            throws QueryEngineException {
        var outputMapper = createOutputDataMapper(application, relation.getEntityName());

        UnlinkEventConsumer onUnlink = new EventConsumerImpl(outputMapper);

        queryEngine.removeLinks(
                application,
                relation,
                targetIds,
                authorizationContext.predicate(),
                onUnlink
        );
    }

    @Override
    public Optional<StoredLinkValue> findLink(
            @NonNull Application application,
            @NonNull LinkRequest linkRequest,
            @NonNull AuthorizationContext authorizationContext) {
        var existingEntityData = queryEngine.findById(application, linkRequest.toEntityRequest(), authorizationContext.predicate())
                .orElseThrow(() -> new EntityIdNotFoundException(linkRequest.toEntityRequest()));
        var targetLink = application.getRequiredEntityByName(linkRequest.getEntityName())
                .findLinkByIdentity(linkRequest.getLinkIdentity(), StoredEntityLink.class)
                .orElseThrow(() -> new LinkNotFoundException(linkRequest));
        var maybeStoredLinkValue = mapAttributeDataToStoredValue(existingEntityData, application, linkRequest.getEntityName(),
                linkRequest.getLinkIdentity(), targetLink.getStorage());
        return maybeStoredLinkValue.flatMap( storedLinkValue -> {
            if (!linkRequest.getVersionConstraint().isSatisfiedBy(storedLinkValue.getVersion())) {
                throw new UnsatisfiedVersionException(storedLinkValue.getVersion(), linkRequest.getVersionConstraint());
            }
            return Optional.of(storedLinkValue);
        });
    }

    private Optional<StoredLinkValue> mapAttributeDataToStoredValue(
            @NonNull EntityData entityData,
            @NonNull Application application,
            @NonNull EntityName entityName,
            @NonNull LinkIdentity linkIdentity,
            @NonNull AttributePath attributePath) {
        return entityData.getNestedAttributeByPath(attributePath)
                .flatMap(attributeData -> {
                    var attribute = application
                            .getPropertyPathResolver()
                            .resolveAttribute(entityName, attributePath)
                            .getAttribute();
                    return switch (attribute) {
                        case SimpleAttribute simpleAttribute when simpleAttribute.getType() == Type.TEXT -> {
                            if (((SimpleAttributeData<?>) attributeData).getValue() != null) {
                                String text = (String) ((SimpleAttributeData<?>) attributeData).getValue();
                                yield Optional.of(
                                        new TextValue(
                                                text,
                                                TextLinkVersion.calculate(entityData.getIdentity(), linkIdentity,
                                                        text)));
                            }
                            yield Optional.empty();
                        }
                        case ContentAttribute contentAttribute -> {
                            var contentStore = contentStoreResolver.resolve(application);
                            var content = new AttributeDataContent(
                                    contentStore,
                                    contentAttribute,
                                    ((CompositeAttributeData) attributeData));
                            if (content.getContentId().isPresent()) {
                                yield Optional.of(new ContentValue(content));
                            }
                            yield Optional.empty();
                        }
                        default -> throw new ApplicationModelException(
                                "Could not map attribute class: " + attribute.getClass() + " at path " + attributePath
                                        + " to a stored link value");
                    };
                });
    }

    @Override
    public Optional<StoredLinkValue> updateLink(
            @NonNull Application application,
            @NonNull LinkRequest linkRequest,
            @NonNull DataEntry value,
            @NonNull AuthorizationContext authorizationContext
    ) throws InvalidPropertyDataException {
        var existingEntityRequest = EntityRequest.forEntity(linkRequest.getEntityName(), linkRequest.getEntityId());
        var existingEntityInstance =  findById(application, existingEntityRequest, authorizationContext)
                .orElseThrow(() -> new EntityIdNotFoundException(existingEntityRequest));
        var existingEntityInstanceIdentity = existingEntityInstance.getIdentity();
        var targetEntity = application.getRequiredEntityByName(linkRequest.getEntityName());
        var targetLink = targetEntity
                .findLinkByIdentity(linkRequest.getLinkIdentity(), StoredEntityLink.class)
                .orElseThrow(() -> new LinkNotFoundException(linkRequest));
        var inputMapper = createInputDataMapper(
                application,
                targetEntity.getName(),
                AttributeAndRelationMapper.from(new SingleDataEntryToDataEntryMapper(targetLink.getStorage()), (r, i) -> Optional.empty() ),
                // We only provide data for the link itself, so this is like updatePartial for entities: missing fields are omitted
                FilterDataEntryMapper.omitMissing(),
                // Updating a link must not modify the audit metadata of the entity
                (attribute, input) -> input);
        var maybeStoredLinkValue = mapAttributeDataToStoredValue(
                new EntityData(existingEntityInstanceIdentity, existingEntityInstance.getAttributeData()),
                application,
                linkRequest.getEntityName(),
                linkRequest.getLinkIdentity(),
                targetLink.getStorage());


        // No stored value means the link data does not exist yet
        var currentVersion = maybeStoredLinkValue.map(StoredLinkValue::getVersion).orElse(Version.nonExisting());
        if (!linkRequest.getVersionConstraint().isSatisfiedBy(currentVersion)) {
            throw new UnsatisfiedVersionException(currentVersion, linkRequest.getVersionConstraint());
        }

        var entityData = new EntityData(
                existingEntityInstanceIdentity,
                inputMapper.mapAttributes(value));
        UpdateEventConsumer noOpConsumer = (app, consumerEntityData, predicate) -> {};

        var updateResult = queryEngine.update(application, entityData, authorizationContext.predicate(), noOpConsumer);
        var updatedEntityData = updateResult.getUpdated();
        return mapAttributeDataToStoredValue(updatedEntityData, application, linkRequest.getEntityName(),
                linkRequest.getLinkIdentity(), targetLink.getStorage());
    }

    private class ResponseOutputDataMapper {
        private final Application application;
        private final EntityName entityName;
        private final List<Attribute> attributes;
        private final Collection<EntityLink> links;
        private final LinkUriProvider linkUriProvider;
        private final ConfigurationProperties configurationProperties;
        private final AttributeMapper<Optional<AttributeData>, PlainDataEntry> attributeMapper;

        public ResponseOutputDataMapper(
            Application application,
            EntityName entityName,
            LinkUriProvider linkUriProvider,
            ConfigurationProperties configurationProperties,
            AttributeMapper<Optional<AttributeData>, PlainDataEntry> attributeMapper
        ) {
            var entity = application.getRequiredEntityByName(entityName);
            this.application = application;
            this.entityName = entityName;
            this.attributes = entity.getAttributes();
            this.links = entity.getLinks();
            this.linkUriProvider = linkUriProvider;
            this.configurationProperties = configurationProperties;
            this.attributeMapper = attributeMapper;

        }

        public InternalEntityInstance mapAttributes(@NonNull EntityData entityData) {
            var data = LinkedHashMap.<String, PlainDataEntry>newLinkedHashMap(attributes.size());
            for (var attribute : attributes) {
                try {
                    if (!attribute.isIgnored()) {
                        data.put(
                                attribute.getName().getValue(),
                                attributeMapper.mapAttribute(attribute, entityData.getAttributeByName(attribute.getName()))
                        );
                    }
                } catch (InvalidPropertyDataException e) {
                    throw new IllegalStateException(
                            "Invalid data from storage for %s (attribute %s)".formatted(
                                    entityData.getIdentity(),
                                    attribute.getName()
                            ),
                            e
                    );
                }
            }

            var linkData = new ArrayList<EntityLinkData>(links.size());

            for (var entityLink : links) {
                createLink(entityData, entityLink)
                        .ifPresent(linkData::add);
            }

            return new InternalEntityInstance(
                    entityData.getIdentity(),
                    Collections.unmodifiableSequencedMap(data),
                    linkData,
                    entityData.getAttributes()
            );
        }

        private Optional<EntityLinkData> createLink(
                EntityData entityData,
                EntityLink entityLink) {

            // If this is a StoredEntityLink, linkUriProvider will render the appropriate href. early return
            if (entityLink instanceof StoredEntityLink storedEntityLink) {
                var maybeStoredLinkValue = mapAttributeDataToStoredValue(entityData, application, entityName,
                        entityLink.getIdentity(), storedEntityLink.getStorage());
                if (maybeStoredLinkValue.isPresent()) {
                    return Optional.of(
                            new EntityLinkData(
                                    entityLink.getIdentity(),
                                    entityLink.getProfile().orElse(null),
                                    linkUriProvider.createStoredDataLinkLink(entityData.getIdentity(), entityLink.getIdentity())
                            )
                    );
                }
            }

            // Whether the link references the %{owner.value} variable
            var hasOwnerValueVariable = entityLink.getFallbackTemplate()
                    .map(t -> t.getTemplate().getSubstitutionVariables().contains(EntityLinkSubstitutionVariables.OWNER_VALUE))
                    .orElse(false);
            if(hasOwnerValueVariable) {
                // Whether the owner has data stored
                var ownerHasData = entityLink.getOwner()
                        .map(owner -> {
                            try {
                                return entityData.getNestedAttributeByPath(owner.as(AttributePath.class), SimpleAttributeData.class).orElseThrow().getValue() != null;
                            } catch (InvalidPropertyPathException e) {
                                throw new IllegalStateException(e);
                            }})
                        .orElse(true);
                if(!ownerHasData) {
                    // If the owner value is referenced and it doesn't have data; don't render the link. early return
                    return Optional.empty();
                }
            }
            return entityLink.getFallbackTemplate().flatMap(template -> createEntityLinkDataWithRenderedFallbackTemplate(template, entityData, entityLink));
        }

        private Optional<EntityLinkData> createEntityLinkDataWithRenderedFallbackTemplate(
                UriTemplateDefinition template,
                EntityData entityData,
                EntityLink entityLink
        ) {
            var linkHref = template.getTemplate().expand(substitutionVariable -> expandTemplateWithVariables(substitutionVariable, entityData, entityLink));
            if (template instanceof AutomationUriTemplateDefinition automationUriTemplateDefinition) {
                var maybeBasePath = configurationProperties.getAutomationSystemBaseUrl(
                        automationUriTemplateDefinition.getAutomationSystem(),
                        automationUriTemplateDefinition.getBasePathName()
                ).map(URI::toASCIIString);

                if (maybeBasePath.isEmpty()) {
                    // If the automation is not registered, omit the link
                    log.warn(
                            "Automation system '{}' base path '{}' is not registered: link {} omitted",
                            automationUriTemplateDefinition.getAutomationSystem(),
                            automationUriTemplateDefinition.getBasePathName(),
                            entityLink.getIdentity()
                    );
                    return Optional.empty();
                }

                linkHref = maybeBasePath.get() + linkHref;
            }

            return Optional.of(new EntityLinkData(
                    entityLink.getIdentity(),
                    entityLink.getProfile().orElse(null),
                    linkHref
            ));
        }

        private String expandTemplateWithVariables(
                EntityLinkSubstitutionVariables substitutionVariable,
                EntityData entityData,
                EntityLink entityLink
        ) {
            return switch (substitutionVariable) {
                case APPLICATION_ID -> configurationProperties.getApplicationId();
                case ENTITY_ID -> entityData.getIdentity().getEntityId().getValue().toString();
                case ENTITY_LINK -> linkUriProvider.createEntityLink(entityData.getIdentity());
                case ENTITY_NAME -> entityData.getName().getValue();
                case OWNER_NAME -> entityLink.getOwner().map(Objects::toString).orElseThrow();
                case OWNER_VALUE -> entityLink.getOwner().map(owner -> {
                    try {
                        return Objects.toString(entityData.getNestedAttributeByPath(owner.as(AttributePath.class),
                                SimpleAttributeData.class).orElseThrow().getValue(), null);
                    } catch (InvalidPropertyPathException e) {
                        throw new IllegalStateException(e);
                    }
                }).orElseThrow();
                case OWNER_LINK -> entityLink.getOwner().map(owner -> switch (owner) {
                    case SimpleAttributePath simpleAttributePath -> linkUriProvider.createAttributeLink(entityData.getIdentity(), simpleAttributePath.getFirst());
                    case SimpleRelationPath simpleRelationPath -> linkUriProvider.createRelationLink(entityData.getIdentity(), simpleRelationPath.getFirst());
                    default -> throw new IllegalStateException("Can not create a link to owner property path '%s'".formatted(owner));
                }).orElseThrow();
            };
        }
    }

    @RequiredArgsConstructor
    private final class EventConsumerImpl implements CreateEventConsumer, UpdateEventConsumer, DeleteEventConsumer,
            LinkEventConsumer, UnlinkEventConsumer {
        private final ResponseOutputDataMapper outputMapper;

        public void onEntityCreate(Application app, EntityData data) {
            domainEventDispatcher.dispatchCreate(app, outputMapper.mapAttributes(data));
        }

        public void onEntityUpdate(Application app, EntityData oldData, EntityData newData) {
            domainEventDispatcher.dispatchUpdate(app, outputMapper.mapAttributes(oldData), outputMapper.mapAttributes(newData));
        }

        public void onEntityDelete(Application app, EntityData data) {
            domainEventDispatcher.dispatchDelete(app, outputMapper.mapAttributes(data));
        }

        public void onLink(Application app, EntityData oldData, EntityData newData) {
            domainEventDispatcher.dispatchUpdate(app, outputMapper.mapAttributes(oldData), outputMapper.mapAttributes(newData));
        }

        public void onUnlink(Application app, EntityData oldData, EntityData newData) {
            domainEventDispatcher.dispatchUpdate(app, outputMapper.mapAttributes(oldData), outputMapper.mapAttributes(newData));
        }
    }

}
