package hu.termosztat.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.termosztat.Reading
import hu.termosztat.ui.theme.tempColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TimeRange(val label: String, val seconds: Long) {
    SIX_HOURS("6 óra", 6 * 3600L),
    TWENTY_FOUR_HOURS("24 óra", 24 * 3600L),
    SEVEN_DAYS("7 nap", 7 * 24 * 3600L)
}

@Composable
fun ChartWidget(
    readings: List<Reading>,
    modifier: Modifier = Modifier
) {
    var selectedRange by remember { mutableStateOf(TimeRange.TWENTY_FOUR_HOURS) }

    // Mintavételezés (downsampling) remember-ben, legfeljebb ~500 pontra
    val processedPoints = remember(readings, selectedRange) {
        if (readings.isEmpty()) return@remember emptyList<Reading>()

        val nowSec = System.currentTimeMillis() / 1000L
        val minTs = nowSec - selectedRange.seconds
        val filtered = readings.filter { it.ts >= minTs }.sortedBy { it.ts }

        if (filtered.size <= 500) {
            filtered
        } else {
            // Ablakos átlagolás max 500 pontra
            val targetSize = 500
            val chunkSize = (filtered.size.toDouble() / targetSize).toInt().coerceAtLeast(1)
            filtered.chunked(chunkSize).map { chunk ->
                val avgTs = chunk.map { it.ts }.average().toLong()
                val avgTemp = chunk.map { it.temp }.average()
                val avgHum = chunk.map { it.hum }.average()
                val anyRelay = chunk.any { it.relay }
                val avgSetpoint = chunk.map { it.setpoint }.average()
                Reading(
                    ts = avgTs,
                    temp = (avgTemp * 10).toInt() / 10.0,
                    hum = (avgHum * 10).toInt() / 10.0,
                    relay = anyRelay,
                    setpoint = (avgSetpoint * 10).toInt() / 10.0
                )
            }
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            // Fejléc + Időtartam választó gombok
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HŐMÉRSÉKLET TÖRTÉNET",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TimeRange.entries.forEach { range ->
                        FilterChip(
                            selected = (selectedRange == range),
                            onClick = { selectedRange = range },
                            label = {
                                Text(
                                    text = range.label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (processedPoints.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Még kevés adat a grafikonhoz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val minTemp = (processedPoints.minOf { minOf(it.temp, it.setpoint) } - 1.0).coerceAtLeast(5.0)
                val maxTemp = (processedPoints.maxOf { maxOf(it.temp, it.setpoint) } + 1.0).coerceAtMost(35.0)
                val tempRange = (maxTemp - minTemp).coerceAtLeast(2.0)

                // Az x tengely mindig a kiválasztott időablakot fedi le (most - 6 óra/24 óra/7 nap .. most),
                // így a feliratok akkor is különbözőek, ha kevés mérés van.
                val maxTime = System.currentTimeMillis() / 1000L
                val minTime = maxTime - selectedRange.seconds
                val timeSpan = selectedRange.seconds

                val primaryColor = MaterialTheme.colorScheme.primary
                val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
                val textColor = MaterialTheme.colorScheme.onSurfaceVariant

                Column(modifier = Modifier.weight(1f)) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        // Y-tengely feliratok (balra)
                        Column(
                            modifier = Modifier
                                .height(220.dp)
                                .padding(end = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            val ySteps = 4
                            for (i in ySteps downTo 0) {
                                val valAtStep = minTemp + (tempRange * i / ySteps)
                                Text(
                                    text = String.format(Locale.getDefault(), "%.1f°", valAtStep),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor
                                )
                            }
                        }

                        // Grafikon rajzterület Canvas
                        Column(modifier = Modifier.weight(1f)) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                            ) {
                                val w = size.width
                                val h = size.height

                                // 1. Rácsvonalak (Y-tengely)
                                val ySteps = 4
                                for (i in 0..ySteps) {
                                    val y = h - (i.toFloat() / ySteps * h)
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(0f, y),
                                        end = Offset(w, y),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }

                                // Segédfüggvények pont koordinátákhoz
                                fun getX(ts: Long): Float {
                                    return (((ts - minTime).toFloat() / timeSpan) * w).coerceIn(0f, w)
                                }

                                fun getY(temp: Double): Float {
                                    val norm = (temp - minTemp) / tempRange
                                    return h - (norm.toFloat() * h)
                                }

                                // 2. Fűtési sávok háttérként (ahol relay == true)
                                var relayStart: Long? = null
                                for (p in processedPoints) {
                                    if (p.relay && relayStart == null) {
                                        relayStart = p.ts
                                    } else if (!p.relay && relayStart != null) {
                                        val x1 = getX(relayStart)
                                        val x2 = getX(p.ts)
                                        drawRect(
                                            color = Color(0xFFFF9800).copy(alpha = 0.2f),
                                            topLeft = Offset(x1, 0f),
                                            size = Size(x2 - x1, h)
                                        )
                                        relayStart = null
                                    }
                                }
                                if (relayStart != null) {
                                    val x1 = getX(relayStart)
                                    val x2 = getX(maxTime)
                                    drawRect(
                                        color = Color(0xFFFF9800).copy(alpha = 0.2f),
                                        topLeft = Offset(x1, 0f),
                                        size = Size(x2 - x1, h)
                                    )
                                }

                                // 3. Célhőmérséklet szaggatott vonal (setpoint)
                                val targetPath = Path()
                                var firstTarget = true
                                for (p in processedPoints) {
                                    val x = getX(p.ts)
                                    val y = getY(p.setpoint)
                                    if (firstTarget) {
                                        targetPath.moveTo(x, y)
                                        firstTarget = false
                                    } else {
                                        targetPath.lineTo(x, y)
                                    }
                                }
                                drawPath(
                                    path = targetPath,
                                    color = Color.White.copy(alpha = 0.7f),
                                    style = Stroke(
                                        width = 2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                    )
                                )

                                // 4. Hőmérséklet folytonos vonal (megszakítás > 5 perc lyukaknál)
                                var tempPath = Path()
                                var isDrawing = false
                                var lastTs = 0L

                                for (p in processedPoints) {
                                    val x = getX(p.ts)
                                    val y = getY(p.temp)

                                    if (!isDrawing || (p.ts - lastTs) > 360L) { // 6 perc feletti lyuk
                                        if (isDrawing) {
                                            drawPath(
                                                path = tempPath,
                                                color = primaryColor,
                                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                            tempPath = Path()
                                        }
                                        tempPath.moveTo(x, y)
                                        isDrawing = true
                                    } else {
                                        tempPath.lineTo(x, y)
                                    }
                                    lastTs = p.ts
                                }
                                if (isDrawing) {
                                    drawPath(
                                        path = tempPath,
                                        color = primaryColor,
                                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                    )
                                }
                            }

                            // X-tengely idő feliratok
                            val timeFormat = if (selectedRange == TimeRange.SEVEN_DAYS) {
                                SimpleDateFormat("MM.dd.", Locale.getDefault())
                            } else {
                                SimpleDateFormat("HH:mm", Locale.getDefault())
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val labelCount = 5
                                for (i in 0 until labelCount) {
                                    val ts = minTime + (timeSpan * i / (labelCount - 1))
                                    Text(
                                        text = timeFormat.format(Date(ts * 1000L)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = textColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Jelmagyarázat a kártya alján
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hőmérséklet
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp, 4.dp)
                            .background(MaterialTheme.colorScheme.primary, shape = CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Hőmérséklet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Célhőmérséklet
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp, 2.dp)
                            .background(Color.Gray)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Célhőmérséklet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Fűtés be
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color(0xFFFF9800).copy(alpha = 0.5f), shape = RoundedCornerShape(2.dp))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Fűtés be",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
