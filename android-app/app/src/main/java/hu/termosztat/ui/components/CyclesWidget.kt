package hu.termosztat.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hu.termosztat.Cycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CyclesWidget(
    cycles: List<Cycle>,
    modifier: Modifier = Modifier
) {
    val nowSec = System.currentTimeMillis() / 1000L
    val twentyFourHoursAgo = nowSec - (24 * 3600L)

    // Elmúlt 24 óra összes fűtési ideje (percben)
    val totalHeatingSeconds24h = cycles.sumOf { cycle ->
        val overlapStart = maxOf(cycle.startTs, twentyFourHoursAgo)
        val overlapEnd = minOf(cycle.endTs, nowSec)
        if (overlapEnd > overlapStart) (overlapEnd - overlapStart) else 0L
    }

    val totalHours = totalHeatingSeconds24h / 3600L
    val totalMins = (totalHeatingSeconds24h % 3600L) / 60L
    val totalTimeText = if (totalHours > 0) "${totalHours} óra ${totalMins} perc" else "${totalMins} perc"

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
            // Fejléc + 24 órás összesítés
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FŰTÉSI CIKLUSOK",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "24 órában: $totalTimeText",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFF9800)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (cycles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Még nincs ciklus.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val dateFormat = SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault())

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(cycles) { cycle ->
                        val durationMins = ((cycle.endTs - cycle.startTs) / 60L).coerceAtLeast(1L)
                        val startStr = dateFormat.format(Date(cycle.startTs * 1000L))

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(Color(0xFFFF9800), shape = CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "$startStr · $durationMins perc",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = String.format(
                                            Locale.getDefault(),
                                            "%.1f → %.1f °C (cél: %.1f)",
                                            cycle.startTemp,
                                            cycle.endTemp,
                                            cycle.setpoint
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Időtartam sáv (arányos bar)
                                val barWidthFraction = (durationMins / 60f).coerceIn(0.1f, 1.0f)
                                Box(
                                    modifier = Modifier
                                        .width((60 * barWidthFraction).dp)
                                        .height(6.dp)
                                        .background(Color(0xFFFF9800).copy(alpha = 0.8f), shape = CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
