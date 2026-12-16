package hu.termosztat.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun BackArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.75f, h * 0.5f)
            lineTo(w * 0.25f, h * 0.5f)
            moveTo(w * 0.45f, h * 0.25f)
            lineTo(w * 0.25f, h * 0.5f)
            lineTo(w * 0.45f, h * 0.75f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun FlameIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.1f)
            cubicTo(w * 0.65f, h * 0.35f, w * 0.85f, h * 0.5f, w * 0.85f, h * 0.7f)
            cubicTo(w * 0.85f, h * 0.88f, w * 0.7f, h * 0.95f, w * 0.5f, h * 0.95f)
            cubicTo(w * 0.3f, h * 0.95f, w * 0.15f, h * 0.88f, w * 0.15f, h * 0.7f)
            cubicTo(w * 0.15f, h * 0.5f, w * 0.35f, h * 0.35f, w * 0.5f, h * 0.1f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

@Composable
fun SyncIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        drawArc(
            color = tint,
            startAngle = 30f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(stroke, stroke),
            size = Size(w - 2 * stroke, h - 2 * stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        val arrowPath = Path().apply {
            moveTo(w * 0.75f, h * 0.1f)
            lineTo(w * 0.92f, h * 0.28f)
            lineTo(w * 0.72f, h * 0.35f)
        }
        drawPath(path = arrowPath, color = tint)
    }
}

@Composable
fun ScheduleIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.1f
        // Calendar box
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.15f, h * 0.25f),
            size = Size(w * 0.7f, h * 0.65f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f),
            style = Stroke(width = stroke)
        )
        // Top line
        drawLine(
            color = tint,
            start = Offset(w * 0.15f, h * 0.45f),
            end = Offset(w * 0.85f, h * 0.45f),
            strokeWidth = stroke
        )
        // Binder pins
        drawLine(color = tint, start = Offset(w * 0.35f, h * 0.15f), end = Offset(w * 0.35f, h * 0.3f), strokeWidth = stroke)
        drawLine(color = tint, start = Offset(w * 0.65f, h * 0.15f), end = Offset(w * 0.65f, h * 0.3f), strokeWidth = stroke)
    }
}

@Composable
fun SettingsIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.1f
        drawCircle(
            color = tint,
            radius = w * 0.22f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = stroke)
        )
        for (i in 0 until 6) {
            val angle = Math.toRadians((i * 60).toDouble())
            val r1 = w * 0.28f
            val r2 = w * 0.42f
            val x1 = (w * 0.5f + r1 * Math.cos(angle)).toFloat()
            val y1 = (h * 0.5f + r1 * Math.sin(angle)).toFloat()
            val x2 = (w * 0.5f + r2 * Math.cos(angle)).toFloat()
            val y2 = (h * 0.5f + r2 * Math.sin(angle)).toFloat()
            drawLine(color = tint, start = Offset(x1, y1), end = Offset(x2, y2), strokeWidth = stroke * 1.2f, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun PlusIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        drawLine(color = tint, start = Offset(w * 0.2f, h * 0.5f), end = Offset(w * 0.8f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = Offset(w * 0.5f, h * 0.2f), end = Offset(w * 0.5f, h * 0.8f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun MinusIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        drawLine(color = tint, start = Offset(w * 0.2f, h * 0.5f), end = Offset(w * 0.8f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun TrashIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.1f
        // Can body
        val path = Path().apply {
            moveTo(w * 0.25f, h * 0.35f)
            lineTo(w * 0.3f, h * 0.85f)
            lineTo(w * 0.7f, h * 0.85f)
            lineTo(w * 0.75f, h * 0.35f)
        }
        drawPath(path = path, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
        // Lid
        drawLine(color = tint, start = Offset(w * 0.15f, h * 0.35f), end = Offset(w * 0.85f, h * 0.35f), strokeWidth = stroke, cap = StrokeCap.Round)
        // Handle
        drawLine(color = tint, start = Offset(w * 0.4f, h * 0.22f), end = Offset(w * 0.6f, h * 0.22f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun EditIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.1f
        val path = Path().apply {
            moveTo(w * 0.7f, h * 0.15f)
            lineTo(w * 0.85f, h * 0.3f)
            lineTo(w * 0.35f, h * 0.8f)
            lineTo(w * 0.15f, h * 0.85f)
            lineTo(w * 0.2f, h * 0.65f)
            close()
        }
        drawPath(path = path, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
    }
}
