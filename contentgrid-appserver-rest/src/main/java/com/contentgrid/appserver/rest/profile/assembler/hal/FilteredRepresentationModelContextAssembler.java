package com.contentgrid.appserver.rest.profile.assembler.hal;

import com.contentgrid.hateoas.spring.server.RepresentationModelContextAssembler;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.RepresentationModel;

abstract class FilteredRepresentationModelContextAssembler<T, R extends RepresentationModel<R>, C> implements RepresentationModelContextAssembler<T, R, C> {

    @Override
    public CollectionModel<R> toCollectionModel(Iterable<? extends T> entities, C context) {
        return StreamSupport.stream(entities.spliterator(), false)
                .flatMap(f -> Stream.ofNullable(toModel(f, context)))
                .collect(Collectors.collectingAndThen(Collectors.toUnmodifiableList(), CollectionModel::of));
    }

}
