package com.contentgrid.appserver.domain.include;

import lombok.Value;

import java.util.Set;

/**
 * Holds a set of inclusion flags, each indicating that some additional metadata should be
 * included with the response.
 */
@Value
public class Includes {
    Set<Include> includes;

    public boolean contains(Include include) {
        return includes.contains(include);
    }

    public static Includes none() {
        return new Includes(Set.of());
    }
}
