package hu.termosztat.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.termosztat.ui.theme.tempColor
import java.util.Locale

/**
 * Hőmérséklet-mérő. A kijelzett értékek az élő állapotból (ESP, 2 mp-es frissítés) vagy a legutóbbi tárolt
 * mérésből jönnek; [ageSec] a mérés kora másodpercben, null = még nincs mérés.
 */
@Composable
fun GaugeWidget(
    temp: Double?,
    hum: Double?,
    relay: Boolean,
    ageSec: Long?,
    targetSetpoint: Double,
    modifier: Modifier = Modifier,
    live: Boolean = false
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        // A tartalom magassága a tartalomtól függ (nincs fillMaxSize/SpaceBetween), így a kártya sosem lesz kisebb nála.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Fejléc
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HŐMÉRSÉKLET ÉS CÉL",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (live) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(Color(0xFF4CAF50), shape = CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ÉLŐ",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF4CAF50)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (temp == null || ageSec == null) {
                // Ha még nincs mérés
                Column(
                    modifier = Modifier
                        .height(200.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "–",
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Még nincs mérés az edge-től.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val isOutdated = ageSec > 180L // > 3 perc
                val activeTempColor = tempColor(temp)

                val ageText = when {
                    ageSec < 60 -> "Épp most"
                    ageSec < 3600 -> "${ageSec / 60} perce"
                    else -> "${ageSec / 3600} órája"
                }

                // Gauge Ívmérő
                // Az ív négyzetes területen él, amely sosem nagyobb a kártya belső szélességénél (és 240 dp-nél),
                // így nem lóg ki a kártyából, és nem fedi a címet.
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    val side = minOf(maxWidth, 240.dp)
                    Box(
                        modifier = Modifier.size(side),
                        contentAlignment = Alignment.Center
                    ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val strokeWidth = 16.dp.toPx()
                        // az átmérő úgy van megválasztva, hogy az ív és a célhőmérséklet-jelölő is belefér
                        val diameter = minOf(w, h) - 2f * (strokeWidth * 0.8f + 6.dp.toPx())
                        val topLeft = Offset((w - diameter) / 2f, (h - diameter) / 2f)
                        val arcSize = Size(diameter, diameter)

                        val startAngle = 135f
                        val sweepAngle = 270f

                        // Háttér ív
                        drawArc(
                            color = Color.Gray.copy(alpha = 0.2f),
                            startAngle = startAngle,
                            sweepAngle = sweepAngle,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )

                        // Aktuális hőmérséklet íve
                        val tempVal = temp.coerceIn(10.0, 30.0)
                        val tempRatio = ((tempVal - 10.0) / 20.0).toFloat()
                        val currentSweep = sweepAngle * tempRatio

                        drawArc(
                            color = activeTempColor,
                            startAngle = startAngle,
                            sweepAngle = currentSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )

                        // Célhőmérséklet jelölő a skálán
                        val targetVal = targetSetpoint.coerceIn(10.0, 30.0)
                        val targetRatio = ((targetVal - 10.0) / 20.0).toFloat()
                        val targetAngleRad = Math.toRadians((startAngle + sweepAngle * targetRatio).toDouble())

                        val radius = diameter / 2f
                        val cx = topLeft.x + radius
                        val cy = topLeft.y + radius

                        val markerOuterX = (cx + (radius + strokeWidth * 0.8f) * Math.cos(targetAngleRad)).toFloat()
                        val markerOuterY = (cy + (radius + strokeWidth * 0.8f) * Math.sin(targetAngleRad)).toFloat()
                        val markerInnerX = (cx + (radius - strokeWidth * 0.8f) * Math.cos(targetAngleRad)).toFloat()
                        val markerInnerY = (cy + (radius - strokeWidth * 0.8f) * Math.sin(targetAngleRad)).toFloat()

                        drawLine(
                            color = Color.White,
                            start = Offset(markerInnerX, markerInnerY),
                            end = Offset(markerOuterX, markerOuterY),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        // Aktuális pont jelző golyó az íven
                        val dotAngleRad = Math.toRadians((startAngle + currentSweep).toDouble())
                        val dotX = (cx + radius * Math.cos(dotAngleRad)).toFloat()
                        val dotY = (cy + radius * Math.sin(dotAngleRad)).toFloat()

                        drawCircle(
                            color = Color.White,
                            radius = strokeWidth * 0.65f,
                            center = Offset(dotX, dotY)
                        )
                        drawCircle(
                            color = activeTempColor,
                            radius = strokeWidth * 0.4f,
                            center = Offset(dotX, dotY)
                        )
                    }

                    // Ív közepén lévő szövegek: a méret az ív méretéhez igazodik
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .alpha(if (isOutdated) 0.5f else 1.0f)
                    ) {
                        Text(
                            text = String.format(Locale.getDefault(), "%.1f °C", temp),
                            fontSize = (side.value * 0.17f).sp,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        if (isOutdated) {
                            Text(
                                text = "Nincs friss adat",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = String.format(Locale.getDefault(), "Cél: %.1f °C", targetSetpoint),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    }   // Box(size)
                }       // BoxWithConstraints

                Spacer(modifier = Modifier.height(12.dp))

                // Állapot chip (FŰT / NEM FŰT)
                val isHeating = relay
                val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.5f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulseAlpha"
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isHeating) Color(0xFFFF9800).copy(alpha = pulseAlpha * 0.25f + 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (isHeating) {
                            FlameIcon(
                                tint = Color(0xFFFF9800),
                                size = 20.dp,
                                modifier = Modifier.alpha(pulseAlpha)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "FŰT",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFFF9800)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(Color.Gray, shape = CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "NEM FŰT",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Alsó apró infó sor: Páratartalom és Mérés kora
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hum != null) String.format(Locale.getDefault(), "Páratartalom: %.0f%%", hum) else "Páratartalom: –",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isOutdated) "Nincs friss adat ($ageText)" else ageText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isOutdated) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isOutdated) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
