package app.smradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A tiny drawn California flag (white field, red stripe, a bear on grass, a red star in the corner) for the
 * "Лос-Анджелес" tab. Drawn with simple shapes so it stays sharp at any size and needs no image file.
 */
@Composable
fun CaliforniaFlag(modifier: Modifier = Modifier.size(width = 22.dp, height = 15.dp)) {
    Canvas(modifier.clip(RoundedCornerShape(2.dp))) {
        val w = size.width
        val h = size.height
        val red = Color(0xFFBF0A30)
        val bear = Color(0xFF6B3F1A)
        drawRect(Color(0xFFF7F3E8))
        drawRect(red, Offset(0f, h * 0.84f), Size(w, h * 0.16f))
        drawRect(Color(0xFF3F7D3A), Offset(w * 0.30f, h * 0.77f), Size(w * 0.62f, h * 0.07f))
        // bear: body, head, four legs
        drawOval(bear, Offset(w * 0.38f, h * 0.40f), Size(w * 0.42f, h * 0.30f))
        drawCircle(bear, h * 0.11f, Offset(w * 0.84f, h * 0.45f))
        for (x in listOf(0.41f, 0.49f, 0.65f, 0.73f)) drawRect(bear, Offset(w * x, h * 0.62f), Size(w * 0.05f, h * 0.15f))
        // star
        val star = Path()
        val cx = w * 0.16f
        val cy = h * 0.22f
        val r = h * 0.13f
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else r * 0.4f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (rad * cos(a)).toFloat()
            val y = cy + (rad * sin(a)).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        drawPath(star, red)
    }
}
