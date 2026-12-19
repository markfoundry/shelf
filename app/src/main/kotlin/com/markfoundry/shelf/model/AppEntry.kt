package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.AppFacts
import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.group.Layer

/**
 * An app as the views see it. Immutable; a new snapshot replaces the whole list.
 * [isPaused]: its work profile is paused (quiet mode). [isSuspended]: the package is suspended (Digital Wellbeing,
 * admin). Both draw greyed.
 */
data class AppEntry(
    val key: AppKey,
    val label: String,
    val facts: AppFacts,
    val category: Category,
    val reason: String,
    val firstInstallTime: Long,
    val isSystem: Boolean,
    val isWork: Boolean,
    val isPaused: Boolean,
    val isSuspended: Boolean = false,
) {
    val greyed: Boolean get() = isPaused || isSuspended

    /** Placed by the owner's own choice (Change category), not by a grouping rule. */
    val isOverride: Boolean get() = reason == Layer.OVERRIDE.id || reason.startsWith(Layer.OVERRIDE.id + ":")
}
