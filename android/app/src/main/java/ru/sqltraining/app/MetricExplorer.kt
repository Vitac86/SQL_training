package ru.sqltraining.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/** Bars share a zero baseline. Signed changes extend left or right. */
internal data class MetricScale(val low: Double, val high: Double) {
    fun fraction(value: Double): Float =
        if (high == low) 0f else ((value - low) / (high - low)).toFloat().coerceIn(0f, 1f)

    companion object {
        fun forValues(values: List<Double>, percent: Boolean): MetricScale {
            if (percent) return MetricScale(0.0, 100.0)
            return MetricScale(minOf(values.minOrNull() ?: 0.0, 0.0), maxOf(values.maxOrNull() ?: 0.0, 0.0))
        }
    }
}

private fun groupLabel(column: String, value: String?): String = when {
    value == null -> "Без группы"
    column == "account_id" -> "Счёт $value"
    column == "period_id" -> "Период $value"
    column == "side" && value == "BUY" -> "Покупки · BUY"
    column == "side" && value == "SELL" -> "Продажи · SELL"
    else -> value
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun MetricExplorer(result: QueryResult, metrics: List<Metric>) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var showTable by rememberSaveable { mutableStateOf(false) }
    val metric = metrics.getOrElse(selected) { metrics.first() }
    val column = result.columns.indexOf(metric.column)
    val values = result.rows.map { it.getOrNull(column)?.toDoubleOrNull() }
    val scale = MetricScale.forValues(values.filterNotNull(), metric.percent)
    val formatter = remember { NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU")) }
    val zero = scale.fraction(0.0)

    val chart = remember { BringIntoViewRequester() }
    var revealed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(result) {
        if (!revealed) {
            chart.bringIntoView()
            revealed = true
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(chart),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            metrics.forEachIndexed { index, option ->
                FilterChip(selected = selected == index, label = { Text(option.label) },
                    onClick = { selected = index })
            }
        }
        result.rows.forEachIndexed { index, row ->
            val value = values[index]
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(groupLabel(result.columns.first(), row.firstOrNull()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(if (value == null) "Нет данных" else formatter.format(value) + if (metric.percent) " %" else "",
                    style = MaterialTheme.typography.titleSmall)
            }
            Canvas(Modifier.fillMaxWidth().height(9.dp)) {
                drawRect(Color(0xFF354453))
                if (value != null) {
                    val edge = scale.fraction(value)
                    drawRect(if (value < 0) Color(0xFFFFB67C) else Green,
                        topLeft = Offset(size.width * minOf(edge, zero), 0f),
                        size = Size(size.width * abs(edge - zero), size.height))
                }
                if (scale.low < 0) drawLine(Color.White, Offset(zero * size.width, 0f),
                    Offset(zero * size.width, size.height), 1.dp.toPx())
            }
        }
        if (metric.percent) Text("Шкала от 0 до 100 %", style = MaterialTheme.typography.bodySmall, color = Muted)
        if (scale.low < 0) Text("Слева от нуля — снижение, справа — рост.", style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(metric.note, style = MaterialTheme.typography.bodyMedium)
    }
    TextButton(onClick = { showTable = !showTable }) { Text(if (showTable) "Скрыть таблицу" else "Показать таблицу") }
    if (showTable) ResultGrid(result, Modifier.fillMaxWidth().heightIn(max = 230.dp))
}
