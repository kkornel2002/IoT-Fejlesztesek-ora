package hu.termosztat.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.termosztat.Block
import hu.termosztat.Config
import hu.termosztat.MAX_SLOTS
import hu.termosztat.DAY_NAMES
import hu.termosztat.Slot
import hu.termosztat.fmtMin
import hu.termosztat.mergeBlocks
import hu.termosztat.parseMinOrNull
import hu.termosztat.splitSpan
import hu.termosztat.validateConfig
import hu.termosztat.ui.components.BackArrowIcon
import hu.termosztat.ui.components.EditIcon
import hu.termosztat.ui.components.PlusIcon
import hu.termosztat.ui.components.TrashIcon
import hu.termosztat.ui.theme.tempColor
import java.util.Locale

@Composable
fun ScheduleScreen(
    draftConfig: Config,
    onUpdateDraft: (Config) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedDay by remember { mutableStateOf(0) } // 0 = Hétfő .. 6 = Vasárnap
    var editingBlock by remember { mutableStateOf<Block?>(null) }
    var isAddingSlot by remember { mutableStateOf(false) }

    // A napi sávokból összefűzött blokkok (egy blokk több napra is átnyúlhat); a kiválasztott napot érintők látszanak.
    val dayBlocks = mergeBlocks(draftConfig.slots).filter { it.touches(selectedDay) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
    ) {
        // Fejléc
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.surface, shape = CircleShape)
                ) {
                    BackArrowIcon(tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = "Heti program szerkesztése",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Idősávok napokra, vagy több napra egybefűzve (pl. péntek 22:00 → hétfő 06:00)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = { isAddingSlot = true },
                shape = RoundedCornerShape(12.dp)
            ) {
                PlusIcon(tint = MaterialTheme.colorScheme.onPrimary, size = 18.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Új sáv hozzáadása", style = MaterialTheme.typography.titleMedium)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Napválasztó Tab sáv (Hétfő .. Vasárnap)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DAY_NAMES.forEachIndexed { index, dayName ->
                val isSelected = (selectedDay == index)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedDay = index }
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = dayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Kiválasztott nap sávjainak listája
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Text(
                    text = "${DAY_NAMES[selectedDay]} – Idősávok",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (dayBlocks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = String.format(
                                Locale.getDefault(),
                                "Nincs megadott sáv ezen a napon.\nEkkor az alapérték érvényes (%.1f °C).",
                                draftConfig.defaultSetpoint
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(dayBlocks) { block ->
                            val sColor = tempColor(block.setpoint)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .background(sColor, shape = CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = block.label(),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = String.format(Locale.getDefault(), "%.1f °C", block.setpoint),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = sColor
                                        )

                                        Spacer(modifier = Modifier.width(16.dp))

                                        // Szerkesztés gomb
                                        IconButton(
                                            onClick = { editingBlock = block }
                                        ) {
                                            EditIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 20.dp)
                                        }

                                        // Törlés gomb
                                        IconButton(
                                            onClick = {
                                                // a blokk minden napi sávját töröljük
                                                val gone = block.slots.toSet()
                                                onUpdateDraft(draftConfig.copy(slots = draftConfig.slots.filterNot { it in gone }))
                                            }
                                        ) {
                                            TrashIcon(tint = Color(0xFFF44336), size = 20.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Új sáv / blokk hozzáadása
    if (isAddingSlot) {
        BlockDialog(
            title = "Új idősáv hozzáadása",
            initial = Block(selectedDay, 480, selectedDay, 1020, 21.0, emptyList()),
            onDismiss = { isAddingSlot = false },
            onConfirm = { sd, sm, ed, em, sp ->
                val err = applyBlock(draftConfig, null, sd, sm, ed, em, sp)
                if (err.first == null) {
                    onUpdateDraft(err.second!!)
                    isAddingSlot = false
                }
                err.first
            }
        )
    }

    // Meglévő sáv / blokk szerkesztése
    editingBlock?.let { block ->
        BlockDialog(
            title = "Idősáv szerkesztése",
            initial = block,
            onDismiss = { editingBlock = null },
            onConfirm = { sd, sm, ed, em, sp ->
                val err = applyBlock(draftConfig, block, sd, sm, ed, em, sp)
                if (err.first == null) {
                    onUpdateDraft(err.second!!)
                    editingBlock = null
                }
                err.first
            }
        )
    }
}

/**
 * Egy blokk beírása a programba: a régi blokk napi sávjai törlődnek, az újak (napokra bontva) bekerülnek.
 * (hibaüzenet, új program): hiba esetén az első nem null, különben a második.
 */
private fun applyBlock(
    cfg: Config, old: Block?, sd: Int, sm: Int, ed: Int, em: Int, sp: Double
): Pair<String?, Config?> {
    val parts = splitSpan(sd, sm, ed, em, sp)
        ?: return Pair("A végének a kezdés után kell lennie (azonos napon a vég későbbi időpont legyen).", null)
    val gone = old?.slots?.toSet() ?: emptySet()
    val slots = cfg.slots.filterNot { it in gone } + parts
    if (slots.size > MAX_SLOTS) return Pair("Legfeljebb $MAX_SLOTS napi sáv fér el a programban.", null)
    val next = cfg.copy(slots = slots)
    val err = validateConfig(next)
    return if (err != null) Pair(err, null) else Pair(null, next)
}

/** Idősáv-szerkesztő: kezdő nap + idő, záró nap + idő. Ha a záró nap másik nap, a sáv több napra nyúlik át. */
@Composable
fun BlockDialog(
    title: String,
    initial: Block,
    onDismiss: () -> Unit,
    onConfirm: (startDay: Int, startMin: Int, endDay: Int, endMin: Int, setpoint: Double) -> String?
) {
    var startDay by remember { mutableStateOf(initial.startDay) }
    var endDay by remember { mutableStateOf(initial.endDay) }
    var startText by remember { mutableStateOf(fmtMin(initial.startMin)) }
    var endText by remember { mutableStateOf(fmtMin(initial.endMin)) }
    var setpoint by remember { mutableStateOf(initial.setpoint) }
    var error by remember { mutableStateOf<String?>(null) }

    @Composable
    fun DayChips(selected: Int, onSelect: (Int) -> Unit) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DAY_NAMES.forEachIndexed { i, name ->
                val sel = (selected == i)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelect(i); error = null }
                ) {
                    Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = name.take(3),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = "Kezdet – nap:", style = MaterialTheme.typography.labelMedium)
                DayChips(startDay) { startDay = it }
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it; error = null },
                    label = { Text("Kezdet ideje (ÓÓ:PP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(text = "Vég – nap:", style = MaterialTheme.typography.labelMedium)
                DayChips(endDay) { endDay = it }
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it; error = null },
                    label = { Text("Vég ideje (ÓÓ:PP, 24:00 is jó)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Több napra: válassz másik záró napot (pl. péntek 22:00 → hétfő 06:00). A program napokra bontva kerül az edge-hez.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Célhőmérséklet
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Cél:", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { setpoint = (setpoint - 0.5).coerceAtLeast(5.0) },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            Text("-", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = String.format(Locale.getDefault(), "%.1f °C", setpoint),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tempColor(setpoint),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        IconButton(
                            onClick = { setpoint = (setpoint + 0.5).coerceAtMost(30.0) },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape)
                        ) {
                            Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                error?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sMin = parseMinOrNull(startText)
                    val eMin = parseMinOrNull(endText)
                    error = if (sMin == null || eMin == null) {
                        "Hibás időpont, a formátum ÓÓ:PP (pl. 06:30)."
                    } else {
                        onConfirm(startDay, sMin, endDay, eMin, setpoint)
                    }
                }
            ) {
                Text("Mentés")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Mégse")
            }
        }
    )
}
