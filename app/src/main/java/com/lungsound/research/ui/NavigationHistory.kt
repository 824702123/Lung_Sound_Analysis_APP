package com.lungsound.research.ui

/**
 * Small explicit back stack for the app's single-activity navigation.
 * Home is not pushed onto the stack; an empty stack means "return Home".
 */
class NavigationHistory(private val limit: Int = 20) {
    private val entries = ArrayDeque<Screen>()

    fun record(current: Screen) {
        if (current == Screen.HOME) return
        if (entries.lastOrNull() == current) return
        entries.addLast(current)
        while (entries.size > limit) entries.removeFirst()
    }

    fun popOrHome(): Screen = entries.removeLastOrNull() ?: Screen.HOME

    fun clear() {
        entries.clear()
    }

    internal fun snapshot(): List<Screen> = entries.toList()
}
