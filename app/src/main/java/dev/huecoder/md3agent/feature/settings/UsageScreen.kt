package dev.huecoder.md3agent.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Monitoring
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.chat.ChatRepository
import dev.huecoder.md3agent.data.usage.BucketUnit
import dev.huecoder.md3agent.data.usage.UsageMetric
import dev.huecoder.md3agent.data.usage.UsagePeriod
import dev.huecoder.md3agent.data.usage.UsageStats
import dev.huecoder.md3agent.data.usage.UsageSummary
import dev.huecoder.md3agent.feature.chat.AxisChart
import dev.huecoder.md3agent.feature.chat.PieChart
import dev.huecoder.md3agent.feature.chat.chartPalette
import dev.huecoder.md3agent.llm.models.ModelDisplayName
import dev.huecoder.md3agent.tools.ChartKind
import dev.huecoder.md3agent.tools.ChartSeries
import dev.huecoder.md3agent.tools.ChartSpec
import dev.huecoder.md3agent.ui.components.SettingsScaffold
import dev.huecoder.md3agent.ui.components.ShapeBadge
import dev.huecoder.md3agent.ui.components.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class UsageViewModel(chats: ChatRepository, private val clock: () -> Long = System::currentTimeMillis) : ViewModel() {
    val period = MutableStateFlow(UsagePeriod.WEEK)
    val metric = MutableStateFlow(UsageMetric.COST)

    val summary: StateFlow<UsageSummary?> = combine(chats.observeUsage(), period) { rows, chosen ->
        UsageStats.summarize(rows, chosen, clock(), ZoneId.systemDefault())
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

@Composable
fun UsageScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { UsageViewModel(it.chats) }
    val period by viewModel.period.collectAsStateWithLifecycle()
    val chosenMetric by viewModel.metric.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    SettingsScaffold(title = stringResource(R.string.settings_usage), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            item(key = "period") {
                Choice(UsagePeriod.entries, period, { stringResource(it.label) }) { viewModel.period.value = it }
            }
            val current = summary ?: return@LazyColumn
            if (current.replies == 0) {
                item(key = "empty") { EmptyUsage() }
                return@LazyColumn
            }
            val metric = if (current.hasCost) chosenMetric else UsageMetric.TOKENS
            item(key = "totals") { TotalsCard(current) }
            if (current.hasCost) {
                item(key = "metric") {
                    Choice(UsageMetric.entries, metric, { stringResource(it.label) }) { viewModel.metric.value = it }
                }
            }
            item(key = "timeline") { TimelineCard(current, metric) }
            item(key = "models") { ModelsCard(current, metric) }
            if (current.hasCost && current.unpricedReplies > 0) {
                item(key = "unpriced") { Note(stringResource(R.string.usage_unpriced, current.unpricedReplies)) }
            }
        }
    }
}

private val UsagePeriod.label: Int
    get() = when (this) {
        UsagePeriod.DAY -> R.string.usage_period_day
        UsagePeriod.WEEK -> R.string.usage_period_week
        UsagePeriod.MONTH -> R.string.usage_period_month
        UsagePeriod.ALL -> R.string.usage_period_all
    }

private val UsageMetric.label: Int
    get() = when (this) {
        UsageMetric.COST -> R.string.usage_metric_cost
        UsageMetric.TOKENS -> R.string.usage_metric_tokens
    }

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

@Composable
private fun UsageCard(title: String?, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CARD_PADDING), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMediumEmphasized) }
            content()
        }
    }
}

@Composable
private fun TotalsCard(summary: UsageSummary) {
    UsageCard(title = null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (summary.hasCost) R.string.usage_spent else R.string.usage_used_tokens),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (summary.hasCost) UsageFormat.money(summary.costUsd) else UsageFormat.tokens(summary.tokens),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (!summary.hasCost) {
                Text(stringResource(R.string.usage_no_prices), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.usage_input), UsageFormat.tokens(summary.inputTokens), Modifier.weight(1f))
            Stat(stringResource(R.string.usage_output), UsageFormat.tokens(summary.outputTokens), Modifier.weight(1f))
            Stat(stringResource(R.string.usage_replies), summary.replies.toString(), Modifier.weight(1f))
        }
        if (summary.cachedTokens > 0) {
            Text(
                stringResource(R.string.usage_cached, UsageFormat.tokens(summary.cachedTokens)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TimelineCard(summary: UsageSummary, metric: UsageMetric) {
    val locale = LocalConfiguration.current.locales[0]
    val palette = chartPalette(1)
    val spec = remember(summary, metric, locale) {
        val formatter = UsageFormat.bucketFormatter(summary.unit, locale)
        val zone = ZoneId.systemDefault()
        ChartSpec(
            kind = ChartKind.BAR,
            title = null,
            unit = null,
            labels = summary.buckets.map { formatter.format(Instant.ofEpochMilli(it.start).atZone(zone)) },
            series = listOf(ChartSeries("", summary.buckets.map { UsageFormat.chartValue(it.value(metric), metric) })),
        )
    }
    val title = stringResource(if (metric == UsageMetric.COST) R.string.usage_timeline_cost else R.string.usage_timeline_tokens)
    UsageCard(title) {
        AxisChart(spec, palette, Modifier.fillMaxWidth().height(TIMELINE_HEIGHT))
    }
}

@Composable
private fun ModelsCard(summary: UsageSummary, metric: UsageMetric) {
    val shares = summary.models.filter { it.value(metric) > 0 }
    if (shares.isEmpty()) return
    val palette = chartPalette(shares.size)
    val total = shares.sumOf { it.value(metric) }.takeIf { it > 0 } ?: 1.0
    UsageCard(stringResource(R.string.usage_by_model)) {
        PieChart(shares.map { it.value(metric) }, palette, Modifier.fillMaxWidth().aspectRatio(PIE_ASPECT).padding(vertical = 4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            shares.forEachIndexed { index, share ->
                ModelRow(
                    color = palette[index % palette.size],
                    name = ModelDisplayName.of(share.modelId),
                    value = if (metric == UsageMetric.COST) UsageFormat.money(share.costUsd) else UsageFormat.tokens(share.tokens),
                    share = UsageFormat.percent(share.value(metric) / total),
                )
            }
        }
    }
}

@Composable
private fun ModelRow(color: Color, name: String, value: String, share: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.size(LEGEND_DOT), shape = CircleShape, color = color) {}
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall)
        Text(share, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun EmptyUsage() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
    ) {
        ShapeBadge(MaterialSymbols.Rounded.Monitoring, size = EMPTY_BADGE)
        Text(stringResource(R.string.usage_empty), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(stringResource(R.string.usage_empty_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Note(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
        Icon(MaterialSymbols.Rounded.Monitoring, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
    }
}

internal object UsageFormat {
    private const val SMALL_MONEY = 0.01
    private const val THOUSAND = 1_000.0
    private const val MILLION = 1_000_000.0
    private val SMALL_DOLLARS = DecimalFormat("$0.0000")
    private val DOLLARS = DecimalFormat("$#,##0.00")
    private val COMPACT = DecimalFormat("0.#")
    private val PERCENT = DecimalFormat("0.#%")

    fun money(value: Double): String = if (value > 0 && value < SMALL_MONEY) SMALL_DOLLARS.format(value) else DOLLARS.format(value)

    fun tokens(value: Long): String = when {
        value >= MILLION -> COMPACT.format(value / MILLION) + "M"
        value >= THOUSAND -> COMPACT.format(value / THOUSAND) + "K"
        else -> value.toString()
    }

    fun percent(fraction: Double): String = PERCENT.format(fraction)

    fun chartValue(value: Double, metric: UsageMetric): Double = if (metric == UsageMetric.TOKENS) value / THOUSAND else value

    fun bucketFormatter(unit: BucketUnit, locale: Locale): DateTimeFormatter = when (unit) {
        BucketUnit.HOUR -> DateTimeFormatter.ofPattern("HH", locale)
        BucketUnit.DAY -> DateTimeFormatter.ofPattern("d.MM", locale)
        BucketUnit.MONTH -> DateTimeFormatter.ofPattern("LLL", locale)
    }
}

private val CARD_GAP = 12.dp
private val CARD_PADDING = 20.dp
private val TIMELINE_HEIGHT = 200.dp
private val LEGEND_DOT = 12.dp
private val EMPTY_BADGE = 72.dp
private const val PIE_ASPECT = 1.6f
