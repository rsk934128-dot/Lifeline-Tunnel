package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.TelemetryTrendPoint
import com.example.ui.theme.*
import com.patrykandpatrick.vico.compose.axis.axisLabelComponent
import com.patrykandpatrick.vico.compose.axis.horizontal.rememberBottomAxis
import com.patrykandpatrick.vico.compose.axis.vertical.rememberStartAxis
import com.patrykandpatrick.vico.compose.chart.Chart
import com.patrykandpatrick.vico.compose.chart.line.lineChart
import com.patrykandpatrick.vico.compose.chart.line.lineSpec
import com.patrykandpatrick.vico.compose.chart.scroll.rememberChartScrollState
import com.patrykandpatrick.vico.compose.component.shape.shader.verticalGradient
import com.patrykandpatrick.vico.compose.m3.style.m3ChartStyle
import com.patrykandpatrick.vico.compose.style.ProvideChartStyle
import com.patrykandpatrick.vico.core.axis.AxisPosition
import com.patrykandpatrick.vico.core.axis.formatter.AxisValueFormatter
import com.patrykandpatrick.vico.core.chart.values.AxisValuesOverrider
import com.patrykandpatrick.vico.core.entry.ChartEntryModelProducer
import com.patrykandpatrick.vico.core.entry.entryOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class TelemetryChartFilter(val label: String, val tag: String) {
    ALL("All", "telemetry_filter_all"),
    BATTERY("Battery", "telemetry_filter_battery"),
    NETWORK("DL / UL", "telemetry_filter_network")
}

@Composable
fun TelemetryChartsCard(
    activeDeviceLabel: String,
    telemetryHistory: List<TelemetryTrendPoint>,
    batteryLevelPct: Int,
    isCharging: Boolean,
    dischargeRatePctPerHr: Double?,
    downloadSpeedText: String,
    uploadSpeedText: String,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(TelemetryChartFilter.ALL) }

    val batteryModelProducer = remember { ChartEntryModelProducer() }
    val networkModelProducer = remember { ChartEntryModelProducer() }

    val renderPoints = remember(telemetryHistory) {
        when {
            telemetryHistory.isEmpty() -> emptyList()
            telemetryHistory.size == 1 -> {
                val p = telemetryHistory.first()
                listOf(p.copy(timestampMs = p.timestampMs - 5_000L), p)
            }
            else -> telemetryHistory
        }
    }

    LaunchedEffect(renderPoints) {
        if (renderPoints.isNotEmpty()) {
            val batteryEntries = renderPoints.mapIndexed { idx, pt ->
                entryOf(idx.toFloat(), pt.batteryPct.coerceIn(0f, 100f))
            }
            val dlEntries = renderPoints.mapIndexed { idx, pt ->
                entryOf(idx.toFloat(), pt.downloadKbps.coerceAtLeast(0f))
            }
            val ulEntries = renderPoints.mapIndexed { idx, pt ->
                entryOf(idx.toFloat(), pt.uploadKbps.coerceAtLeast(0f))
            }
            batteryModelProducer.setEntries(batteryEntries)
            networkModelProducer.setEntries(dlEntries, ulEntries)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeAxisFormatter = remember(renderPoints) {
        AxisValueFormatter<AxisPosition.Horizontal.Bottom> { value, _ ->
            val idx = value.roundToInt().coerceIn(0, (renderPoints.size - 1).coerceAtLeast(0))
            val point = renderPoints.getOrNull(idx)
            if (point == null) {
                ""
            } else if (idx == renderPoints.lastIndex) {
                "Now"
            } else {
                timeFormat.format(Date(point.timestampMs))
            }
        }
    }

    val batteryAxisFormatter = remember {
        AxisValueFormatter<AxisPosition.Vertical.Start> { value, _ ->
            "${value.roundToInt()}%"
        }
    }

    val throughputAxisFormatter = remember {
        AxisValueFormatter<AxisPosition.Vertical.Start> { value, _ ->
            when {
                value >= 1024f -> String.format(Locale.US, "%.1fM", value / 1024f)
                value >= 10f -> "${value.roundToInt()}K"
                else -> String.format(Locale.US, "%.1fK", value)
            }
        }
    }

    val batteryDelta = remember(telemetryHistory) {
        if (telemetryHistory.size < 2) {
            0
        } else {
            (telemetryHistory.last().batteryPct - telemetryHistory.first().batteryPct).roundToInt()
        }
    }

    val peakDlKbps = remember(telemetryHistory) {
        telemetryHistory.maxOfOrNull { it.downloadKbps } ?: 0f
    }
    val peakUlKbps = remember(telemetryHistory) {
        telemetryHistory.maxOfOrNull { it.uploadKbps } ?: 0f
    }

    val batteryAccent = when {
        isCharging -> CyberSecondary
        batteryLevelPct in 0..20 -> CyberError
        batteryLevelPct in 21..45 -> CyberTertiary
        else -> CyberPrimary
    }

    val runtimeText = remember(batteryLevelPct, isCharging, dischargeRatePctPerHr) {
        if (batteryLevelPct !in 0..100) {
            "--"
        } else {
            val effectiveRate = (dischargeRatePctPerHr ?: 6.5).coerceAtLeast(0.5)
            val totalMins = ((batteryLevelPct / effectiveRate) * 60.0).roundToInt().coerceAtLeast(1)
            val h = totalMins / 60
            val m = totalMins % 60
            val dur = if (h > 0) "${h}h ${m}m" else "${m}m"
            if (isCharging) "⚡ ~$dur" else "⏱ $dur"
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = CyberSurface),
        border = BorderStroke(1.dp, CyberSecondary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("telemetry_charts_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CyberSecondary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ShowChart,
                            contentDescription = "Telemetry Charts",
                            tint = CyberSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "TELEMETRY CHARTS",
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                color = CyberTextPrimary,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.6.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Last 10 Minutes • $activeDeviceLabel",
                            style = TextStyle(
                                fontSize = 10.sp,
                                color = CyberTextSecondary
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = CyberPrimary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CyberPrimary.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "${telemetryHistory.size} PTS • 10M",
                        style = TextStyle(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = CyberPrimary
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Live Summary Row + Filter Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = CyberBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CyberSurfaceVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                            contentDescription = "Battery Status",
                            tint = batteryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text(
                                text = if (batteryLevelPct >= 0) "$batteryLevelPct% • $runtimeText" else "--",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = batteryAccent
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dischargeRatePctPerHr?.let { String.format(Locale.US, "%.1f%%/hr avg", it) } ?: "Power Monitor",
                                style = TextStyle(fontSize = 9.sp, color = CyberTextMuted),
                                maxLines = 1
                            )
                        }
                    }
                }

                Surface(
                    color = CyberBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CyberSurfaceVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "Throughput Summary",
                            tint = CyberSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text(
                                text = "↓$downloadSpeedText",
                                style = TextStyle(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberPrimary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "↑$uploadSpeedText",
                                style = TextStyle(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberSecondary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Chart View Filter Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryChartFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    Surface(
                        color = if (selected) CyberSecondary.copy(alpha = 0.2f) else CyberBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) CyberSecondary else CyberSurfaceVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedFilter = filter }
                            .testTag(filter.tag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = filter.label,
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (selected) CyberSecondary else CyberTextSecondary
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (renderPoints.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .background(CyberBackground.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .border(1.dp, CyberSurfaceVariant, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QueryStats,
                            contentDescription = "Collecting Telemetry",
                            tint = CyberSecondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Collecting live 10-minute telemetry samples...",
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyberTextPrimary
                            )
                        )
                        Text(
                            text = "Battery level and DL/UL throughput will plot every 5 seconds.",
                            style = TextStyle(fontSize = 10.sp, color = CyberTextMuted)
                        )
                    }
                }
            } else {
                ProvideChartStyle(
                    chartStyle = m3ChartStyle(
                        axisLabelColor = CyberTextSecondary,
                        axisGuidelineColor = CyberSurfaceVariant,
                        axisLineColor = CyberSurfaceVariant,
                        entityColors = listOf(CyberPrimary, CyberSecondary, CyberTertiary)
                    )
                ) {
                    // 1. Battery Level Trend Chart (Last 10 Minutes)
                    if (selectedFilter == TelemetryChartFilter.ALL || selectedFilter == TelemetryChartFilter.BATTERY) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(batteryAccent, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "BATTERY LEVEL TREND (%)",
                                        style = TextStyle(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = CyberTextSecondary
                                        )
                                    )
                                }
                                val deltaText = when {
                                    batteryDelta > 0 -> "+$batteryDelta% (10m)"
                                    batteryDelta < 0 -> "$batteryDelta% (10m)"
                                    else -> "Steady"
                                }
                                Text(
                                    text = deltaText,
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = batteryAccent
                                    )
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                                    .background(CyberBackground.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                    .border(1.dp, CyberSurfaceVariant, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("battery_trend_chart")
                            ) {
                                Chart(
                                    chart = lineChart(
                                        lines = listOf(
                                            lineSpec(
                                                lineColor = batteryAccent,
                                                lineBackgroundShader = verticalGradient(
                                                    arrayOf(
                                                        batteryAccent.copy(alpha = 0.35f),
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                        ),
                                        axisValuesOverrider = AxisValuesOverrider.fixed(minY = 0f, maxY = 100f)
                                    ),
                                    chartModelProducer = batteryModelProducer,
                                    modifier = Modifier.fillMaxSize(),
                                    startAxis = rememberStartAxis(
                                        label = axisLabelComponent(
                                            color = CyberTextSecondary,
                                            textSize = 9.sp
                                        ),
                                        valueFormatter = batteryAxisFormatter
                                    ),
                                    bottomAxis = rememberBottomAxis(
                                        label = axisLabelComponent(
                                            color = CyberTextSecondary,
                                            textSize = 9.sp
                                        ),
                                        valueFormatter = timeAxisFormatter
                                    ),
                                    isZoomEnabled = false,
                                    chartScrollState = rememberChartScrollState()
                                )
                            }
                        }
                    }

                    // 2. Network Throughput Trend Chart (DL / UL, Last 10 Minutes)
                    if (selectedFilter == TelemetryChartFilter.ALL || selectedFilter == TelemetryChartFilter.NETWORK) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "NETWORK THROUGHPUT (DL / UL)",
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = CyberTextSecondary
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(CyberPrimary, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "DL",
                                            style = TextStyle(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = CyberPrimary
                                            )
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(CyberSecondary, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "UL",
                                            style = TextStyle(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = CyberSecondary
                                            )
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(144.dp)
                                    .background(CyberBackground.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                    .border(1.dp, CyberSurfaceVariant, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("throughput_trend_chart")
                            ) {
                                Chart(
                                    chart = lineChart(
                                        lines = listOf(
                                            lineSpec(
                                                lineColor = CyberPrimary,
                                                lineBackgroundShader = verticalGradient(
                                                    arrayOf(
                                                        CyberPrimary.copy(alpha = 0.30f),
                                                        Color.Transparent
                                                    )
                                                )
                                            ),
                                            lineSpec(
                                                lineColor = CyberSecondary,
                                                lineBackgroundShader = verticalGradient(
                                                    arrayOf(
                                                        CyberSecondary.copy(alpha = 0.24f),
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                        )
                                    ),
                                    chartModelProducer = networkModelProducer,
                                    modifier = Modifier.fillMaxSize(),
                                    startAxis = rememberStartAxis(
                                        label = axisLabelComponent(
                                            color = CyberTextSecondary,
                                            textSize = 9.sp
                                        ),
                                        valueFormatter = throughputAxisFormatter
                                    ),
                                    bottomAxis = rememberBottomAxis(
                                        label = axisLabelComponent(
                                            color = CyberTextSecondary,
                                            textSize = 9.sp
                                        ),
                                        valueFormatter = timeAxisFormatter
                                    ),
                                    isZoomEnabled = false,
                                    chartScrollState = rememberChartScrollState()
                                )
                            }

                            Text(
                                text = String.format(
                                    Locale.US,
                                    "10m Peak • ↓%.1f KB/s  ↑%.1f KB/s",
                                    peakDlKbps,
                                    peakUlKbps
                                ),
                                style = TextStyle(
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = CyberTextMuted
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
