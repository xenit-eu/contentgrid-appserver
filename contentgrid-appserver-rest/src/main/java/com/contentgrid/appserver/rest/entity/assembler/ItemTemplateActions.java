package com.contentgrid.appserver.rest.entity.assembler;

import com.contentgrid.appserver.application.model.values.PathSegmentName;
import java.util.Set;
import lombok.NonNull;

/**
 * The HAL-FORMS item action labels a policy verified for one document.
 * <p>
 * These are the wire labels of the policy bundle ({@code item:update}, {@code item:delete},
 * {@code relation:add:<path segment>}, {@code relation:set:<path segment>}, {@code relation:clear:<path segment>}).
 * A relation label carries the relation's configured source path segment, which is not the template key: relation
 * templates are keyed by the relation's link name.
 * <p>
 * An unrestricted instance permits every action, which is how callers without policy-verified actions (non-sidecar
 * modes) keep rendering the full set of templates.
 */
public final class ItemTemplateActions {

    private static final String ITEM_UPDATE = "item:update";
    private static final String ITEM_DELETE = "item:delete";
    private static final String RELATION_ADD = "relation:add";
    private static final String RELATION_SET = "relation:set";
    private static final String RELATION_CLEAR = "relation:clear";

    private final boolean restricted;
    private final Set<String> permitted;

    private ItemTemplateActions(boolean restricted, Set<String> permitted) {
        this.restricted = restricted;
        this.permitted = permitted;
    }

    /**
     * @return actions that are not policy-gated, so every template the model supports is advertised
     */
    public static ItemTemplateActions unrestricted() {
        return new ItemTemplateActions(false, Set.of());
    }

    /**
     * @param permittedActions the action labels the policy verified as true for one document
     */
    public static ItemTemplateActions restrictedTo(@NonNull Set<String> permittedActions) {
        return new ItemTemplateActions(true, Set.copyOf(permittedActions));
    }

    public boolean itemUpdate() {
        return permits(ITEM_UPDATE);
    }

    public boolean itemDelete() {
        return permits(ITEM_DELETE);
    }

    public boolean relationAdd(@NonNull PathSegmentName sourcePathSegment) {
        return permits(relationLabel(RELATION_ADD, sourcePathSegment));
    }

    public boolean relationSet(@NonNull PathSegmentName sourcePathSegment) {
        return permits(relationLabel(RELATION_SET, sourcePathSegment));
    }

    public boolean relationClear(@NonNull PathSegmentName sourcePathSegment) {
        return permits(relationLabel(RELATION_CLEAR, sourcePathSegment));
    }

    private boolean permits(String action) {
        return !this.restricted || this.permitted.contains(action);
    }

    private static String relationLabel(String action, PathSegmentName sourcePathSegment) {
        return action + ":" + sourcePathSegment.getValue();
    }
}
