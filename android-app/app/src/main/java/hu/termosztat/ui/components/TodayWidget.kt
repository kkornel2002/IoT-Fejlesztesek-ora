package hu.termosztat.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.termosztat.Config
import hu.termosztat.DAY_NAMES
import hu.termosztat.Slot
import hu.termosztat.fmtMin
import hu.termosztat.ui.theme.tempColor
import java.util.Calendar
import java.util.Locale

@Composable
fun TodayWidget(
    draftConfig: Config,
    onUpdateConfig: (Config) -> Unit,
    modifier: Modifier = Modifier
) {
    val cal = Calendar.getInstance()
    // Calendar.DAY_OF_WEEK: Sunday=1, Monday=2.. -> convert to 0=Hétfő..6=Vasárnap
    val todayWeekday = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val currentMinuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val todayName = DAY_NAMES.getOrElse(todayWeekday) { "Mai nap" }

    val todaySlots = draftConfig.slots
        .filter { it.weekday == todayWeekday }
        .sortedBy { it.startMin }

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
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Fejléc
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MA – $todayName".uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!draftConfig.manual) {
            Spacer(modifier = Modifier.height(14.dp))

            // 24 órás idősáv Canvas
            val defaultColor = tempColor(draftConfig.defaultSetpoint).copy(alpha = 0.35f)

            Column(modifier = Modifier.fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                ) {
                    val w = size.width
                    val h = size.height

                    // Alapérték háttér sáv
                    drawRoundRect(
                        color = defaultColor,
                        topLeft = Offset(0f, 0f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(8.dp.toPx())
                    )

                    // Mai sávok kirajzolása
                    for (slot in todaySlots) {
                        val xStart = (slot.startMin / 1440f) * w
                        val xEnd = (slot.endMin / 1440f) * w
                        val slotWidth = (xEnd - xStart).coerceAtLeast(2f)

                        drawRoundRect(
                            color = tempColor(slot.setpoint),
                            topLeft = Offset(xStart, 0f),
                            size = Size(slotWidth, h),
                            cornerRadius = CornerRadius(4.dp.toPx())
                        )
                    }

                    // Vertikális "MOST" vonal
                    val nowX = (currentMinuteOfDay / 1440f) * w
                    drawLine(
                        color = Color.Red,
                        start = Offset(nowX, -4.dp.toPx()),
                        end = Offset(nowX, h + 4.dp.toPx()),
                        strokeWidth = 3.dp.toPx()
                    )
                    drawCircle(
                        color = Color.Red,
                        radius = 4.dp.toPx(),
                        center = Offset(nowX, -4.dp.toPx())
                    )
                }

                // Óra skála: 0, 6, 12, 18, 24
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("0", "6", "12", "18", "24").forEach { hourLabel ->
                        Text(
                            text = hourLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mai sávok listája
            if (todaySlots.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(Locale.getDefault(), "Nincs sáv mára, az alapérték érvényes: %.1f °C", draftConfig.defaultSetpoint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (slot in todaySlots) {
                        val isActive = currentMinuteOfDay in slot.startMin until slot.endMin
                        val sColor = tempColor(slot.setpoint)

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isActive) sColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = if (isActive) androidx.compose.foundation.BorderStroke(1.5.dp, sColor) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(sColor, shape = CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${fmtMin(slot.startMin)} – ${fmtMin(slot.endMin)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isActive) {
                                        Text(
                                            text = "AKTÍV  ",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = sColor
                                        )
                                    }
                                    Text(
                                        text = String.format(Locale.getDefault(), "%.1f °C", slot.setpoint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = sColor
                                    )
                                }
                            }
                        }
                    }
                }
            }

            }   // if (!draftConfig.manual)

            Spacer(modifier = Modifier.height(14.dp))

            // ÜZEMMÓD: Automatikus (heti program) / Manuális (fix célhőmérséklet)
            ModeSwitch(
                manual = draftConfig.manual,
                onChange = { onUpdateConfig(draftConfig.copy(manual = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // A manuális célhőmérséklet mindig itt van; a "Manuális" gombra nyomva lép életbe.
            // Automatikus módban halványan látszik (előre beállítható), az alapérték a Beállításokban van.
            SetpointStepper(
                title = "Manuális célhőmérséklet",
                hint = if (draftConfig.manual) "A heti program szünetel, a készülék ezt a hőmérsékletet tartja. Mentés után lép életbe."
                       else "Akkor lép életbe, ha a Manuális gombra nyomsz.",
                value = draftConfig.manualSetpoint,
                active = draftConfig.manual,
                onChange = { onUpdateConfig(draftConfig.copy(manualSetpoint = it)) }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Hiszterézis kijelzése
            Text(
                text = String.format(Locale.getDefault(), "Hiszterézis: ±%.1f °C", draftConfig.hysteresis),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


/** Kétállású kapcsoló: Automatikus (heti program) / Manuális (fix hőmérséklet). */
@Composable
private fun ModeSwitch(manual: Boolean, onChange: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeChip("Automatikus", selected = !manual, modifier = Modifier.weight(1f)) { onChange(false) }
            ModeChip("Manuális", selected = manual, modifier = Modifier.weight(1f)) { onChange(true) }
        }
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            maxLines = 1,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Hőmérséklet-állító: a cím és a leírás fent, alatta [−] érték [+]. Keskeny oszlopban sem lóg ki: az érték kitölti a maradék helyet. */
@Composable
private fun SetpointStepper(title: String, hint: String, value: Double, active: Boolean, onChange: (Double) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().alpha(if (active) 1f else 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onChange(((value - 0.5).coerceAtLeast(5.0))) },
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surface, shape = CircleShape)
                ) {
                    MinusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                }
                Text(
                    text = String.format(Locale.getDefault(), "%.1f °C", value),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = tempColor(value),
                    maxLines = 1,
                    softWrap = false
                )
                IconButton(
                    onClick = { onChange(((value + 0.5).coerceAtMost(30.0))) },
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surface, shape = CircleShape)
                ) {
                    PlusIcon(tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                }
            }
        }
    }
}
