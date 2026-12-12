package app.hapi.companion.feature.settings

import app.hapi.data.api.ApiError
import app.hapi.protocol.wire.ProviderUsageWindow
import app.hapi.protocol.wire.UsageSummaryResponse
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Wire values of the `range` query param (web `UsageRange`). */
enum class UsageRange(val wireValue: String, val days: Int?) {
    SEVEN_DAYS("7d", 7),
    THIRTY_DAYS("30d", 30),
    ALL("all", null),
}

/** Transport seam (`HapiApi.getUsageSummary`) so JVM tests fake the hub. */
fun interface UsageGateway {
    suspend fun summary(range: String, timeZone: String): UsageSummaryResponse
}

/**
 * Remaining quota of the providers this hub is wired to (2026-12-05).
 *
 * The token dashboard answers "how much did I spend"; this answers "how much
 * is left". Both live on the same screen, like CC Switch's usage panel, but
 * the numbers come from two places: hub token rows here, provider APIs in
 * [ProviderQuotaGateway].
 */
data class ProviderQuota(
    val flavor: String,
    val providerName: String?,
    val windows: List<ProviderUsageWindow>,
    /** This plan served the latest successful request. */
    val isActive: Boolean = false,
    /** CC Switch's configured primary, which may be rate-limited while a backup serves. */
    val isCurrent: Boolean = false,
)

/** Transport seam: machines × flavors → readable quota windows. [force] bypasses caches. */
fun interface ProviderQuotaGateway {
    suspend fun quotas(force: Boolean): List<ProviderQuota>
}

sealed interface UsageUiState {
    data object Loading : UsageUiState

    data class Error(
        val message: String?,
        /** 403: the hub rejected a non-owner namespace — explain, don't retry. */
        val isForbidden: Boolean,
    ) : UsageUiState

    data class Data(
        val summary: UsageSummaryResponse,
        /** Chart series: calendar-filled for 7d/30d, sparse for all. */
        val dailyBars: List<UsageMath.DailyBar>,
    ) : UsageUiState
}

/**
 * Usage-dashboard state: one in-flight load per range selection (a range
 * switch cancels the previous fetch), device zone for both the `timeZone`
 * param and the calendar fill so the two agree on day keys.
 */
class UsageViewModel(
    private val gateway: UsageGateway,
    private val scope: CoroutineScope,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Injectable for deterministic calendar-fill tests. */
    private val today: () -> LocalDate = { LocalDate.now(zone) },
    /** Provider quota rows; failures degrade to an empty section, never an error. */
    private val providerQuotaGateway: ProviderQuotaGateway = ProviderQuotaGateway { _ -> emptyList() },
) {

    private val mutableRange = MutableStateFlow(UsageRange.SEVEN_DAYS)

    val range: StateFlow<UsageRange> = mutableRange.asStateFlow()

    private val mutableState = MutableStateFlow<UsageUiState>(UsageUiState.Loading)

    val state: StateFlow<UsageUiState> = mutableState.asStateFlow()

    /** Current provider quota; empty until loaded or when nothing is readable. */
    private val mutableQuotas = MutableStateFlow<List<ProviderQuota>>(emptyList())

    val quotas: StateFlow<List<ProviderQuota>> = mutableQuotas.asStateFlow()

    /** True while the quota request is in flight; distinct from "loaded, nothing to show". */
    private val mutableQuotasLoading = MutableStateFlow(true)

    val quotasLoading: StateFlow<Boolean> = mutableQuotasLoading.asStateFlow()

    private var loadJob: Job? = null

    private var quotaJob: Job? = null

    fun start() {
        if (loadJob == null) load(mutableRange.value)
        if (quotaJob == null) loadQuotas()
    }

    fun setRange(range: UsageRange) {
        if (mutableRange.value == range) return
        mutableRange.value = range
        load(range)
    }

    fun retry() {
        load(mutableRange.value)
        loadQuotas(force = true)
    }

    /** Manual refresh from the top bar: summary and provider quota together. */
    fun refresh() {
        load(mutableRange.value)
        loadQuotas(force = true)
    }

    private fun loadQuotas(force: Boolean = false) {
        quotaJob?.cancel()
        mutableQuotasLoading.value = true
        quotaJob = scope.launch {
            mutableQuotas.value = try {
                providerQuotaGateway.quotas(force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Quota is a bonus row; a dead provider must not break the dashboard.
                emptyList()
            }
            mutableQuotasLoading.value = false
        }
    }

    private fun load(range: UsageRange) {
        loadJob?.cancel()
        mutableState.value = UsageUiState.Loading
        loadJob = scope.launch {
            mutableState.value = try {
                val summary = gateway.summary(range.wireValue, zone.id)
                UsageUiState.Data(
                    summary = summary,
                    dailyBars = UsageMath.dailyBars(summary.daily, range.days, today()),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UsageUiState.Error(
                    message = e.message,
                    isForbidden = (e as? ApiError)?.status == 403,
                )
            }
        }
    }
}
