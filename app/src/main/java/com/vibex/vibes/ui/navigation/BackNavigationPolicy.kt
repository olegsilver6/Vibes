package com.vibex.vibes.ui.navigation

internal const val EXIT_CONFIRM_WINDOW_MS = 2_000L

internal enum class BackAction {
    POP_PREVIOUS,
    GO_HOME,
    SHOW_EXIT_HINT,
    EXIT_APP
}

internal class DoubleBackExitTracker(
    private val windowMs: Long = EXIT_CONFIRM_WINDOW_MS
) {
    private var lastBackPressMs: Long = Long.MIN_VALUE

    fun onBackPressed(nowMs: Long): Boolean {
        val withinWindow = lastBackPressMs != Long.MIN_VALUE &&
            (nowMs - lastBackPressMs) in 0L..windowMs
        return if (withinWindow) {
            lastBackPressMs = Long.MIN_VALUE
            true
        } else {
            lastBackPressMs = nowMs
            false
        }
    }

    fun reset() {
        lastBackPressMs = Long.MIN_VALUE
    }
}

internal fun resolveBackAction(
    isHomeRoute: Boolean,
    isTopLevelTab: Boolean,
    hasPreviousEntry: Boolean,
    nowMs: Long,
    exitTracker: DoubleBackExitTracker
): BackAction {
    if (isHomeRoute) {
        return if (exitTracker.onBackPressed(nowMs)) {
            BackAction.EXIT_APP
        } else {
            BackAction.SHOW_EXIT_HINT
        }
    }
    exitTracker.reset()
    return if (isTopLevelTab || !hasPreviousEntry) BackAction.GO_HOME else BackAction.POP_PREVIOUS
}
