package com.contentgrid.appserver.domain.paging;

import com.contentgrid.appserver.domain.data.EntityRevision;
import com.contentgrid.appserver.domain.values.ItemCount;
import com.contentgrid.hateoas.pagination.api.Pagination;
import com.contentgrid.hateoas.pagination.api.PaginationControls;
import com.contentgrid.hateoas.pagination.api.Slice;
import java.util.List;
import java.util.Optional;
import lombok.NonNull;
import lombok.Value;

/**
 * A page of readable {@link EntityRevision revisions} of a single entity, in descending revision number order.
 */
@Value
public class RevisionSlice implements Slice<EntityRevision> {
    List<EntityRevision> revisions;

    PaginationControls controls;

    @NonNull
    ItemCount totalItemCount;

    @Override
    public List<EntityRevision> getContent() {
        return revisions;
    }

    @Override
    public Pagination getPagination() {
        return controls.current();
    }

    @Override
    public Pagination current() {
        return controls.current();
    }

    @Override
    public Optional<Pagination> next() {
        return controls.next();
    }

    @Override
    public Optional<Pagination> previous() {
        return controls.previous();
    }

    @Override
    public Pagination first() {
        return controls.first();
    }
}
