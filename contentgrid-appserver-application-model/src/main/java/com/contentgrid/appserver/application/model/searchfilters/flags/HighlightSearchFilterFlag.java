package com.contentgrid.appserver.application.model.searchfilters.flags;

import com.contentgrid.appserver.application.model.exceptions.InvalidFlagException;
import com.contentgrid.appserver.application.model.searchfilters.BaseAttributeSearchFilter;
import com.contentgrid.appserver.application.model.searchfilters.SearchFilter;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Enables highlighting of the matches of a search filter.
 * <p>
 * On a filter whose attribute path crosses a relation, highlights show values of related entities that the user may
 * not be allowed to read, because only the permissions on the searched entity are checked.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class HighlightSearchFilterFlag implements SearchFilterFlag {

    public static final HighlightSearchFilterFlag INSTANCE = new HighlightSearchFilterFlag();

    @Override
    public void checkSupported(SearchFilter searchFilter) {
        // Support for the filtered attribute is validated by the Application, where the attribute path is resolved
        if (!(searchFilter instanceof BaseAttributeSearchFilter)) {
            throw new InvalidFlagException("Flag Highlight is only supported on attribute search filters");
        }
    }
}
