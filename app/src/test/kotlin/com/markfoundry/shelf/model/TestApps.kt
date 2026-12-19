package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.AppFacts
import com.markfoundry.shelf.group.Category

/** Small builders for model tests. */
object TestApps {
    fun app(
        pkg: String, label: String = pkg.substringAfterLast('.'), category: Category = Category.OTHER,
        installed: Long = 0L, system: Boolean = false, serial: Long = 0L, paused: Boolean = false,
    ) = AppEntry(
        key = AppKey(pkg, "$pkg.Main", serial),
        label = label,
        facts = AppFacts(pkg, label, isSystem = system),
        category = category,
        reason = "test",
        firstInstallTime = installed,
        isSystem = system,
        isWork = serial != 0L,
        isPaused = paused,
    )

    fun apps(n: Int, category: Category, prefix: String = "p") = (1..n).map { app("$prefix.app%02d".format(it), "App %02d".format(it), category) }
}
