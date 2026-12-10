package app.hapi.companion.di

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide count of in-flight transfers (downloads and uploads).
 *
 * A route switch rebuilds [HubGraph] and closes the old one, which cancels
 * whatever its OkHttp clients were streaming. The selector reads [active] and
 * holds speed switches while anything is moving; failover still runs, because
 * a dead route has already broken the transfer.
 */
class TransferRegistry {

    private val mutableActive = MutableStateFlow(0)

    /** Number of transfers currently running. */
    val active: StateFlow<Int> = mutableActive

    /** Marks one transfer as started; call [TransferToken.end] in `finally`. */
    fun begin(): TransferToken {
        mutableActive.update { it + 1 }
        return TransferToken {
            mutableActive.update { count -> (count - 1).coerceAtLeast(0) }
        }
    }
}

/** Idempotent release handle: double [end] never under-counts. */
class TransferToken internal constructor(private val release: () -> Unit) {
    private val ended = AtomicBoolean(false)

    fun end() {
        if (ended.compareAndSet(false, true)) release()
    }
}
