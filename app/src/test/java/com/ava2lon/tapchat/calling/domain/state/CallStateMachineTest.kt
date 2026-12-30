package com.ava2lon.tapchat.calling.domain.state

import com.ava2lon.tapchat.calling.domain.model.CallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStateMachineTest {
    @Test
    fun outgoingCallFollowsLegalProgression() {
        assertEquals(CallState.INITIATING, CallStateMachine.transition(CallState.IDLE, CallState.INITIATING))
        assertEquals(CallState.RINGING, CallStateMachine.transition(CallState.INITIATING, CallState.RINGING))
        assertEquals(CallState.CONNECTING, CallStateMachine.transition(CallState.RINGING, CallState.CONNECTING))
        assertEquals(CallState.CONNECTED, CallStateMachine.transition(CallState.CONNECTING, CallState.CONNECTED))
        assertEquals(CallState.ENDED, CallStateMachine.transition(CallState.CONNECTED, CallState.ENDED))
    }

    @Test
    fun reconnectCanReturnToConnected() {
        assertTrue(CallStateMachine.canTransition(CallState.CONNECTED, CallState.RECONNECTING))
        assertEquals(CallState.CONNECTED, CallStateMachine.transition(CallState.RECONNECTING, CallState.CONNECTED))
    }

    @Test
    fun ringingCallCanBeRejectedMissedOrCancelled() {
        assertTrue(CallStateMachine.canTransition(CallState.RINGING, CallState.REJECTED))
        assertTrue(CallStateMachine.canTransition(CallState.RINGING, CallState.MISSED))
        assertTrue(CallStateMachine.canTransition(CallState.RINGING, CallState.CANCELLED))
    }

    @Test
    fun terminalStatesCannotTransition() {
        listOf(
            CallState.ENDED,
            CallState.REJECTED,
            CallState.MISSED,
            CallState.FAILED,
            CallState.CANCELLED
        ).forEach { state ->
            assertTrue(CallStateMachine.isTerminal(state))
            assertFalse(CallStateMachine.canTransition(state, CallState.CONNECTING))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun illegalTransitionIsRejected() {
        CallStateMachine.transition(CallState.IDLE, CallState.CONNECTED)
    }
}
