package com.stockfileexplorer.app.ui

/** Only the current visible ordering can contribute paths; filtered-out files are never selected. */
internal fun pathsInInclusiveRange(orderedPaths: List<String>, first: String, last: String): List<String> {
    val a = orderedPaths.indexOf(first)
    val b = orderedPaths.indexOf(last)
    if (a < 0 || b < 0) return emptyList()
    return orderedPaths.subList(minOf(a, b), maxOf(a, b) + 1)
}
