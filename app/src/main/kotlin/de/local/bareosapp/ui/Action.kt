package de.local.bareosapp.ui

import de.local.bareos.core.session.BareosError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface ActionState {
    data object Idle : ActionState
    data object Running : ActionState
    data class Done(val message: String) : ActionState
    data class Failed(val error: BareosError) : ActionState
}

/** Fuehrt veraendernde Befehle aus; Doppeltipps starten nichts zweimal. */
class ActionRunner(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<ActionState>(ActionState.Idle)
    val state: StateFlow<ActionState> = _state

    fun start(block: suspend () -> String) {
        if (!_state.compareAndSet(ActionState.Idle, ActionState.Running)) return
        scope.launch {
            _state.value = try {
                ActionState.Done(block())
            } catch (e: Throwable) {
                ActionState.Failed(e.asBareosError())
            }
        }
    }

    fun reset() {
        if (_state.value != ActionState.Running) _state.value = ActionState.Idle
    }
}
