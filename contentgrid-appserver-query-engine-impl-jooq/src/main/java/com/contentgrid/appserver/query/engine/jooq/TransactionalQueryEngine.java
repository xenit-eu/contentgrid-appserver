package com.contentgrid.appserver.query.engine.jooq;

import com.contentgrid.appserver.application.model.Application;
import com.contentgrid.appserver.application.model.Entity;
import com.contentgrid.appserver.domain.values.EntityId;
import com.contentgrid.appserver.domain.values.EntityRequest;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.appserver.domain.values.RelationRequest;
import com.contentgrid.appserver.query.engine.api.CreateEventConsumer;
import com.contentgrid.appserver.query.engine.api.DeleteEventConsumer;
import com.contentgrid.appserver.query.engine.api.EntityIdAndVersion;
import com.contentgrid.appserver.query.engine.api.LinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.QueryEngine;
import com.contentgrid.appserver.query.engine.api.UnlinkEventConsumer;
import com.contentgrid.appserver.query.engine.api.UpdateResult;
import com.contentgrid.appserver.query.engine.api.data.EntityCreateData;
import com.contentgrid.appserver.query.engine.api.data.EntityData;
import com.contentgrid.appserver.query.engine.api.data.QueryPageData;
import com.contentgrid.appserver.query.engine.api.data.SliceData;
import com.contentgrid.appserver.query.engine.api.data.SortData;
import com.contentgrid.appserver.query.engine.api.exception.ConcurrencyFailureException;
import com.contentgrid.appserver.query.engine.api.exception.QueryEngineException;
import com.contentgrid.thunx.predicates.model.ThunkExpression;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@RequiredArgsConstructor
public class TransactionalQueryEngine implements QueryEngine {
    @NonNull
    private final QueryEngine delegate;

    @NonNull
    private final PlatformTransactionManager transactionManager;

    @Setter
    private int maxRetries = 3;

    private <T> T runInReadOnlyTransaction(Supplier<T> callable) {
        var tpl = new TransactionTemplate(transactionManager);
        tpl.setReadOnly(true);

        return tpl.execute(tx -> callable.get());
    }

    private <T> T runInWriteTransaction(Supplier<T> callable) {
        var tpl = new TransactionTemplate(transactionManager);

        ConcurrencyFailureException lastException;
        int i = maxRetries;
        do {
            i--;
            try {
                return tpl.execute(tx -> callable.get());
            } catch(ConcurrencyFailureException e) {
                lastException = e;
            }
        } while (i >= 0);

        throw lastException;
    }

    @Override
    public SliceData findAll(@NonNull Application application, @NonNull Entity entity,
            @NonNull ThunkExpression<Boolean> expression, SortData sortData, @NonNull QueryPageData page)
            throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.findAll(application, entity, expression, sortData, page)
        );
    }

    @Override
    public SliceData findAll(@NonNull Application application, @NonNull Entity entity,
            @NonNull ThunkExpression<Boolean> expression, SortData sortData, @NonNull QueryPageData page,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.findAll(application, entity, expression, sortData, page, templatePredicates)
        );
    }

    @Override
    public Optional<EntityData> findById(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitReadPredicate) throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.findById(application, entityRequest, permitReadPredicate)
        );
    }

    @Override
    public Optional<EntityData> findById(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitReadPredicate,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.findById(application, entityRequest, permitReadPredicate, templatePredicates)
        );
    }

    @Override
    public EntityData create(@NonNull Application application, @NonNull EntityCreateData data,
            @NonNull ThunkExpression<Boolean> permitCreatePredicate,
            @NonNull CreateEventConsumer createEventConsumer) throws QueryEngineException {
        return runInWriteTransaction(() ->
                delegate.create(application, data, permitCreatePredicate, createEventConsumer)
        );
    }

    @Override
    public EntityData create(@NonNull Application application, @NonNull EntityCreateData data,
            @NonNull ThunkExpression<Boolean> permitCreatePredicate,
            @NonNull CreateEventConsumer createEventConsumer,
            @NonNull Map<String, ThunkExpression<Boolean>> templatePredicates) throws QueryEngineException {
        return runInWriteTransaction(() ->
                delegate.create(application, data, permitCreatePredicate, createEventConsumer, templatePredicates)
        );
    }

    @Override
    public UpdateResult update(@NonNull Application application, @NonNull EntityData data,
            @NonNull ThunkExpression<Boolean> permitUpdatePredicate,
            @NonNull com.contentgrid.appserver.query.engine.api.UpdateEventConsumer updateEventConsumer) throws QueryEngineException {
        return runInWriteTransaction(() ->
                delegate.update(application, data, permitUpdatePredicate, updateEventConsumer)
        );
    }

    @Override
    public Optional<EntityData> delete(@NonNull Application application, @NonNull EntityRequest entityRequest,
            @NonNull ThunkExpression<Boolean> permitDeletePredicate,
            @NonNull DeleteEventConsumer deleteEventConsumer) throws QueryEngineException {
        return runInWriteTransaction(() ->
                delegate.delete(application, entityRequest, permitDeletePredicate, deleteEventConsumer)
        );
    }

    @Override
    public boolean isLinked(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull EntityId targetId, @NonNull ThunkExpression<Boolean> permitReadPredicate)
            throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.isLinked(application, relationRequest, targetId, permitReadPredicate)
        );
    }

    @Override
    public Optional<EntityIdAndVersion> findTarget(@NonNull Application application,
            @NonNull RelationRequest relationRequest, @NonNull ThunkExpression<Boolean> permitReadPredicate)
            throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.findTarget(application, relationRequest, permitReadPredicate)
        );
    }

    @Override
    public EntityIdAndVersion setLink(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull EntityId targetId, @NonNull ThunkExpression<Boolean> permitUpdatePredicate,
            @NonNull LinkEventConsumer linkEventConsumer)
            throws QueryEngineException {
        return runInWriteTransaction(() ->
                delegate.setLink(application, relationRequest, targetId, permitUpdatePredicate, linkEventConsumer));
    }

    @Override
    public void unsetLink(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull ThunkExpression<Boolean> permitUpdatePredicate, @NonNull UnlinkEventConsumer unlinkEventConsumer) throws QueryEngineException {
        runInWriteTransaction(() -> {
            delegate.unsetLink(application, relationRequest, permitUpdatePredicate, unlinkEventConsumer);
            return null;
        });

    }

    @Override
    public void addLinks(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull Set<EntityId> targetIds, @NonNull ThunkExpression<Boolean> permitUpdatePredicate,
            @NonNull LinkEventConsumer linkEventConsumer)
            throws QueryEngineException {
        runInWriteTransaction(() -> {
            delegate.addLinks(application, relationRequest, targetIds, permitUpdatePredicate, linkEventConsumer);
            return null;
        });

    }

    @Override
    public void removeLinks(@NonNull Application application, @NonNull RelationRequest relationRequest,
            @NonNull Set<EntityId> targetIds, @NonNull ThunkExpression<Boolean> permitUpdatePredicate,
            @NonNull UnlinkEventConsumer unlinkEventConsumer)
            throws QueryEngineException {
        runInWriteTransaction(() -> {
            delegate.removeLinks(application, relationRequest, targetIds, permitUpdatePredicate, unlinkEventConsumer);
            return null;
        });
    }

    @Override
    public ItemCount count(@NonNull Application application, @NonNull Entity entity,
            @NonNull ThunkExpression<Boolean> expression) throws QueryEngineException {
        return runInReadOnlyTransaction(() ->
                delegate.count(application, entity, expression)
        );
    }
}
