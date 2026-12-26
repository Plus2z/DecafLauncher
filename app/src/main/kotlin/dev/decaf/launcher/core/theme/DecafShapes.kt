package dev.decaf.launcher.core.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Shapes
import androidx.compose.material3.toPath
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

object DecafCornerTokens {
    val None = 0.dp
    val ExtraSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val LargeIncreased = 20.dp
    val ExtraLarge = 28.dp
    val ExtraLargeIncreased = 32.dp
    val ExtraExtraLarge = 48.dp
}

val DecafShapes = Shapes(
    extraSmall = RoundedCornerShape(DecafCornerTokens.ExtraSmall),
    small = RoundedCornerShape(DecafCornerTokens.Small),
    medium = RoundedCornerShape(DecafCornerTokens.Medium),
    large = RoundedCornerShape(DecafCornerTokens.Large),
    extraLarge = RoundedCornerShape(DecafCornerTokens.ExtraLarge),
)

enum class ExpressiveIconShape(val label: String) {
    SYSTEM_DEFAULT("默认"),
    CIRCLE("正圆"),
    SQUIRCLE("方圆"),
    COOKIE_9("九瓣饼干"),
    CLOVER_4("四叶草"),
    SOFT_BURST("柔光星芒"),
}

val ExpressiveIconShape.hasMask: Boolean
    get() = this != ExpressiveIconShape.SYSTEM_DEFAULT

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ExpressiveIconShape.toRoundedPolygon(): RoundedPolygon = when (this) {
    ExpressiveIconShape.SYSTEM_DEFAULT,
    ExpressiveIconShape.CIRCLE -> MaterialShapes.Circle
    ExpressiveIconShape.SQUIRCLE -> MaterialShapes.Square
    ExpressiveIconShape.COOKIE_9 -> MaterialShapes.Cookie9Sided
    ExpressiveIconShape.CLOVER_4 -> MaterialShapes.Clover4Leaf
    ExpressiveIconShape.SOFT_BURST -> MaterialShapes.SoftBurst
}

class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    private val composePath = Path()
    private val matrix = Matrix()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        composePath.reset()
        morph.toPath(progress.coerceIn(0f, 1f), composePath)
        matrix.reset()
        matrix.scale(size.width, size.height)
        composePath.transform(matrix)
        return Outline.Generic(composePath)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun ExpressiveIconShape.toComposeShape(): Shape = when (this) {
    ExpressiveIconShape.SYSTEM_DEFAULT -> RectangleShape
    ExpressiveIconShape.CIRCLE -> CircleShape
    ExpressiveIconShape.SQUIRCLE -> RoundedCornerShape(26)
    else -> MorphPolygonShape(
        morph = Morph(toRoundedPolygon(), toRoundedPolygon()),
        progress = 0f,
    )
}

fun Modifier.clipIconMask(shape: ExpressiveIconShape): Modifier =
    if (shape.hasMask) clip(shape.toComposeShape()) else this
