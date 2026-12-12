package com.contentgrid.appserver.rest.entity;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.application.model.exceptions.EntityDefinitionNotFoundException;
import com.contentgrid.appserver.application.model.i18n.UserLocales;
import com.contentgrid.appserver.application.model.values.PathSegmentName;
import com.contentgrid.appserver.domain.DatamodelApi;
import com.contentgrid.appserver.domain.authorization.AuthorizationContext;
import com.contentgrid.appserver.domain.data.InvalidPropertyDataException;
import com.contentgrid.appserver.domain.data.RequestInputData;
import com.contentgrid.appserver.domain.paging.cursor.EncodedCursorPagination;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.version.ExactlyVersion;
import com.contentgrid.appserver.domain.values.version.VersionConstraint;
import com.contentgrid.appserver.domain.values.exception.EntityIdNotFoundException;
import com.contentgrid.appserver.rest.EncodedCursorPaginationHandlerMethodArgumentResolver;
import com.contentgrid.appserver.rest.VersionConstraintArgumentResolver;
import com.contentgrid.appserver.rest.VersionValidator;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModel;
import com.contentgrid.appserver.rest.entity.assembler.EntityDataRepresentationModelAssembler;
import com.contentgrid.appserver.rest.data.ConversionServiceRequestInputData;
import com.contentgrid.appserver.rest.data.DataTypeExceptionSpecifyingRequestInputData;
import com.contentgrid.appserver.rest.data.MultipartRequestInputData;
import com.contentgrid.appserver.rest.data.conversion.StringDataEntryToRelationDataEntryConverter;
import com.contentgrid.appserver.rest.hal.forms.HalFormsEntityTag;
import com.contentgrid.appserver.rest.hal.forms.HalFormsNegotiation;
import com.contentgrid.appserver.rest.hal.links.factory.LinkFactoryProvider;
import com.contentgrid.appserver.rest.mapping.SpecializedOnEntity;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.propertyeditors.StringArrayPropertyEditor;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;

@RestController
@SpecializedOnEntity(entityPathVariable = "entityName")
@RequiredArgsConstructor
public class EntityRestController {

    private final DatamodelApi datamodelApi;
    private final ConversionService conversionService;
    private final EntityDataRepresentationModelAssembler assembler;
    private final VersionValidator versionValidator;
    private final VersionConstraintArgumentResolver versionConstraintArgumentResolver;

    private Entity getEntityOrThrow(Application application, PathSegmentName entityName) {
        return application.getEntityByPathSegment(entityName)
                .orElseThrow(() -> new EntityDefinitionNotFoundException(entityName.getValue()));
    }

    /**
     * Template permissions are only projected into the domain when the response is rendered as HAL-FORMS; the
     * projection is SQL work that only form rendering consumes. The restriction itself is kept, so a response that
     * still turns out to be HAL-FORMS fails closed instead of advertising unverified forms.
     */
    private static AuthorizationContext withTemplateProjections(AuthorizationContext authorizationContext,
            WebRequest webRequest) {
        if (HalFormsNegotiation.isHalForms(webRequest)) {
            return authorizationContext;
        }
        return new AuthorizationContext(authorizationContext.predicate(), authorizationContext.user(),
                authorizationContext.restrictTemplates(), Map.of());
    }

    /**
     * A response is permission-dependent only when an OPA sidecar verified the templates and the response is
     * negotiated as HAL-FORMS. Plain HAL, JSON and non-sidecar responses keep their existing validators and caching.
     */
    private static boolean restrictedHalForms(AuthorizationContext authorizationContext, WebRequest webRequest) {
        return authorizationContext.restrictTemplates() && HalFormsNegotiation.isHalForms(webRequest);
    }

    /**
     * The templates of a sidecar HAL-FORMS response are a statement of the caller's permissions, so the response must
     * not be shared and it must not be confused with another negotiated representation.
     */
    private static <B extends ResponseEntity.HeadersBuilder<B>> B permissionDependent(B response) {
        return response.header(HttpHeaders.CACHE_CONTROL, "private")
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT);
    }

    // Workaround for https://github.com/spring-projects/spring-framework/issues/23820
    // We need this so you can have a single ?sort=foo,asc parameter without it splitting on the comma
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.registerCustomEditor(String[].class, new StringArrayPropertyEditor(null));
    }

    @GetMapping("/{entityName}")
    public ResponseEntity<CollectionModel<EntityDataRepresentationModel>> listEntity(
            Application application,
            @PathVariable PathSegmentName entityName,
            AuthorizationContext authorizationContext,
            WebRequest webRequest,
            @RequestParam MultiValueMap<String, String> params,
            EncodedCursorPagination pagination,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) {
        // Remove pagination query parameters
        var paramsWithoutPaging = MultiValueMap.fromMultiValue(new HashMap<>(params));
        paramsWithoutPaging.remove(EncodedCursorPaginationHandlerMethodArgumentResolver.CURSOR_NAME);
        paramsWithoutPaging.remove(EncodedCursorPaginationHandlerMethodArgumentResolver.SIZE_NAME);
        paramsWithoutPaging.remove(EncodedCursorPaginationHandlerMethodArgumentResolver.SORT_NAME);

        var entity = getEntityOrThrow(application, entityName);
        var results = datamodelApi.findAll(application, entity, paramsWithoutPaging, pagination,
                withTemplateProjections(authorizationContext, webRequest));

        var model = assembler.withContext(application, entity.getName(), userLocales, linkFactoryProvider,
                        paramsWithoutPaging, pagination, authorizationContext.restrictTemplates())
                .toCollectionModel(results);

        if (restrictedHalForms(authorizationContext, webRequest)) {
            return permissionDependent(ResponseEntity.ok()).body(model);
        }
        return ResponseEntity.ok(model);
    }

    @GetMapping("/{entityName}/{id}")
    public ResponseEntity<EntityDataRepresentationModel> getEntity(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            VersionConstraint versionConstraint,
            WebRequest webRequest,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) {
        var entity = getEntityOrThrow(application, entityName);

        var result = datamodelApi.findById(
                        application,
                        EntityRequest.forEntity(entity.getName(), id),
                        withTemplateProjections(authorizationContext, webRequest)
                )
                .orElseThrow(() -> new EntityIdNotFoundException(entity.getName(), id));

        var version = result.getIdentity().getVersion();

        // Only a sidecar HAL-FORMS item advertises policy-dependent templates, so only that representation needs a
        // validator that changes with them; every other representation keeps the row version as its validator.
        if (restrictedHalForms(authorizationContext, webRequest) && version instanceof ExactlyVersion exactlyVersion) {
            var model = assembler.withContext(application, entity.getName(), userLocales, linkFactoryProvider,
                    authorizationContext.restrictTemplates()).toModel(result);
            var representationTag = HalFormsEntityTag.create(exactlyVersion.getVersion(), model.getTemplates().keySet());

            // Only If-Match is a row-version precondition here; If-None-Match was just compared to the representation
            var ifMatch = versionConstraintArgumentResolver.resolveIfMatch(webRequest);
            if (versionValidator.checkRepresentationVersion(webRequest, ifMatch, version, representationTag)) {
                return permissionDependent(ResponseEntity.status(HttpStatus.NOT_MODIFIED))
                        .eTag(representationTag.toString())
                        .build();
            }
            return permissionDependent(ResponseEntity.ok())
                    .eTag(representationTag.toString())
                    .body(model);
        }

        if (versionValidator.checkVersion(webRequest, versionConstraint, version)) {
            return null; // The response headers inside webRequest are modified as side effect
        }

        var body = assembler.withContext(application, entity.getName(), userLocales, linkFactoryProvider,
                authorizationContext.restrictTemplates()).toModel(result);
        var ok = ResponseEntity.ok().eTag(versionValidator.calculateETag(version));
        if (restrictedHalForms(authorizationContext, webRequest)) {
            // Unversioned items cannot be revalidated, but their forms are still permission-dependent
            return permissionDependent(ok).body(body);
        }
        return ok.body(body);
    }

    @PostMapping("/{entityName}")
    public ResponseEntity<EntityDataRepresentationModel> createEntity(
            Application application,
            @PathVariable PathSegmentName entityName,
            @RequestBody RequestInputData data,
            AuthorizationContext authorizationContext,
            WebRequest webRequest,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) throws InvalidPropertyDataException {
        var entity = getEntityOrThrow(application, entityName);

        GenericConversionService conversionService = new GenericConversionService();
        conversionService.addConverter(new StringDataEntryToRelationDataEntryConverter(application));

        var result = datamodelApi.create(
                application,
                entity.getName(),
                new ConversionServiceRequestInputData(data, conversionService),
                withTemplateProjections(authorizationContext, webRequest)
        );

        var model = assembler.withContext(application, entity.getName(), userLocales, linkFactoryProvider,
                authorizationContext.restrictTemplates()).toModel(result);
        return ResponseEntity
                .created(model.getRequiredLink(IanaLinkRelations.SELF).toUri())
                .eTag(versionValidator.calculateETag(result.getIdentity().getVersion()))
                .body(model);
    }

    @PostMapping(value = "/{entityName}", consumes = {MediaType.MULTIPART_FORM_DATA_VALUE, MediaType.APPLICATION_FORM_URLENCODED_VALUE})
    public ResponseEntity<EntityDataRepresentationModel> createEntity(
            Application application,
            @PathVariable PathSegmentName entityName,
            NativeWebRequest request,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) throws InvalidPropertyDataException {
        var inputData = new ConversionServiceRequestInputData(
                MultipartRequestInputData.fromRequest(request),
                conversionService
        );
        return createEntity(application, entityName, new DataTypeExceptionSpecifyingRequestInputData(inputData), authorizationContext, request, userLocales, linkFactoryProvider);
    }

    @PutMapping("/{entityName}/{id}")
    public ResponseEntity<?> update(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            VersionConstraint requestedVersion,
            @RequestBody RequestInputData data,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) throws InvalidPropertyDataException {
        var entity = getEntityOrThrow(application, entityName);

        var updateResult = datamodelApi.update(
                application,
                EntityRequest.forEntity(entity.getName(), id)
                        .withVersionConstraint(requestedVersion),
                data,
                authorizationContext
        );
        return ResponseEntity.noContent()
                .eTag(versionValidator.calculateETag(updateResult.getIdentity().getVersion()))
                .build();
    }

    @PatchMapping("/{entityName}/{id}")
    public ResponseEntity<?> updatePartial(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            VersionConstraint requestedVersion,
            @RequestBody RequestInputData data,
            AuthorizationContext authorizationContext,
            UserLocales userLocales,
            LinkFactoryProvider linkFactoryProvider
    ) throws InvalidPropertyDataException {
        var entity = getEntityOrThrow(application, entityName);

        var updateResult = datamodelApi.updatePartial(
                application,
                EntityRequest.forEntity(entity.getName(), id)
                        .withVersionConstraint(requestedVersion),
                data,
                authorizationContext
        );

        return ResponseEntity.noContent()
                .eTag(versionValidator.calculateETag(updateResult.getIdentity().getVersion()))
                .build();
    }

    @DeleteMapping("/{entityName}/{id}")
    public ResponseEntity<?> deleteEntity(
            Application application,
            @PathVariable PathSegmentName entityName,
            @PathVariable EntityId id,
            VersionConstraint requestedVersion,
            AuthorizationContext authorizationContext
    ) {
        var entity = getEntityOrThrow(application, entityName);

        var request = EntityRequest.forEntity(entity.getName(), id).withVersionConstraint(requestedVersion);
        datamodelApi.deleteEntity(application, request, authorizationContext);
        return ResponseEntity.noContent().build();
    }

}
