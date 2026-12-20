package com.lungsound.research.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NavigationHistoryTest {
    @Test
    fun exampleModelsThenSettingsBackReturnsToModels() {
        val history = NavigationHistory()
        history.record(Screen.HOME)      // Home -> Models
        history.record(Screen.MODELS)    // Models -> Settings
        assertThat(history.popOrHome()).isEqualTo(Screen.MODELS)
        assertThat(history.popOrHome()).isEqualTo(Screen.HOME)
        assertThat(history.popOrHome()).isEqualTo(Screen.HOME)
    }

    @Test
    fun homeClearsHistory() {
        val history = NavigationHistory()
        history.record(Screen.HOME)
        history.record(Screen.MODELS)
        history.record(Screen.SETTINGS)
        history.clear()
        assertThat(history.popOrHome()).isEqualTo(Screen.HOME)
    }

    @Test
    fun duplicatePreviousEntryIsNotDuplicated() {
        val history = NavigationHistory()
        history.record(Screen.MODELS)
        history.record(Screen.MODELS)
        assertThat(history.snapshot()).containsExactly(Screen.MODELS)
    }
}
