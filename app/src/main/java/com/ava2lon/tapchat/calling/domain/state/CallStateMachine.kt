package com.ava2lon.tapchat.calling.domain.state

import com.ava2lon.tapchat.calling.domain.model.CallState

object CallStateMachine {
    private val transitions = mapOf(
        CallState.IDLE to setOf(CallState.INITIATING, CallState.RINGING),
        CallState.INITIATING to setOf(CallState.RINGING, CallState.FAILED, CallState.CANCELLED),
        CallState.RINGING to setOf(
            CallState.CONNECTING, CallState.REJECTED, CallState.MISSED,
            CallState.CANCELLED, CallState.FAILED
        ),
        CallState.CONNECTING to setOf(
            CallState.CONNECTED, CallState.RECONNECTING, CallState.ENDED, CallState.FAILED
        ),
        CallState.CONNECTED to setOf(CallState.RECONNECTING, CallState.ENDED, CallState.FAILED),
        CallState.RECONNECTING to setOf(CallState.CONNECTED, CallState.ENDED, CallState.FAILED)
    )

    fun canTransition(from: CallState, to: CallState): Boolean =
        to in transitions[from].orEmpty()

    fun transition(from: CallState, to: CallState): CallState {
        require(canTransition(from, to)) { "Illegal call transition: $from -> $to" }
        return to
    }

    fun isTerminal(state: CallState): Boolean = state in setOf(
        CallState.ENDED, CallState.REJECTED, CallState.MISSED,
        CallState.FAILED, CallState.CANCELLED
    )
}
