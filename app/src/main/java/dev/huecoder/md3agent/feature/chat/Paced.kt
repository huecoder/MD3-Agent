package dev.huecoder.md3agent.feature.chat

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

internal fun <T> Flow<T>.paced(intervalMs: Long): Flow<T> = flow {
    conflate().collect { value ->
        emit(value)
        delay(intervalMs)
    }
}
