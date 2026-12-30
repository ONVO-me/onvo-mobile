package me.onvo.core.text

/** Lightweight non-suspending mutual exclusion lock for lazy [StringTable] cache updates. */
internal expect class TableLock() {
    fun <T> withLock(block: () -> T): T
}
