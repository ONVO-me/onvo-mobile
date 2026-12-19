package me.onvo.core.collection

/**
 * Returns a new list containing all elements of this list followed by elements from [newElements]
 * whose key (via [idSelector]) is not already present, preserving order.
 *
 * Mirrors iOS `Core/Extensions/Collections.swift` (`Array.appendDeduplicated`).
 */
inline fun <T, K> List<T>.appendDeduplicated(
    newElements: Iterable<T>,
    crossinline idSelector: (T) -> K,
): List<T> {
    val seen = HashSet<K>(size + 16)
    val result = ArrayList<T>(size + 16)
    for (item in this) {
        if (seen.add(idSelector(item))) {
            result.add(item)
        }
    }
    for (item in newElements) {
        if (seen.add(idSelector(item))) {
            result.add(item)
        }
    }
    return result
}

/** In-place variant appending only elements whose key is not already present. */
inline fun <T, K> MutableList<T>.addAllDeduplicated(
    newElements: Iterable<T>,
    crossinline idSelector: (T) -> K,
) {
    val seen = HashSet<K>(size + 16)
    for (item in this) {
        seen.add(idSelector(item))
    }
    for (item in newElements) {
        if (seen.add(idSelector(item))) {
            add(item)
        }
    }
}
