package com.personal.saavnplayer.ui

import com.personal.saavnplayer.ui.components.MainTab

/** Keep one entry per tab and make Home the root. Selecting Home clears tab history. */
internal fun selectTab(history: List<MainTab>, tab: MainTab): List<MainTab> = when {
    tab == MainTab.HOME -> listOf(MainTab.HOME)
    history.last() == tab -> history
    else -> history.filterNot { it == tab } + tab
}

internal enum class BackStep { PLAYER, DETAIL, TAB, SYSTEM }

// Dialogs, bottom sheets, menus and the keyboard have their own Android back dispatch.
internal fun backStep(player: Boolean, detail: Boolean, history: List<MainTab>): BackStep = when {
    player -> BackStep.PLAYER
    detail -> BackStep.DETAIL
    history.size > 1 -> BackStep.TAB
    else -> BackStep.SYSTEM
}
