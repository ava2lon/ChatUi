package com.ava2lon.tapchat.domain.model

data class MessageReactionSummary(
    val counts: Map<String, Int> = emptyMap(),
    val mine: Set<String> = emptySet()
)
