package dev.huecoder.md3agent.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private const val VIEWPORT = 24f
private const val BODY_RADIUS = 7f
private const val EYE_RADIUS = 1.3f
private const val EYE_DIAMETER = EYE_RADIUS * 2

val GhostIcon: ImageVector = ImageVector.Builder(
    name = "Ghost",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = VIEWPORT,
    viewportHeight = VIEWPORT,
).path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
    moveTo(12f, 2f)
    arcToRelative(BODY_RADIUS, BODY_RADIUS, 0f, false, false, -BODY_RADIUS, BODY_RADIUS)
    verticalLineToRelative(12f)
    lineToRelative(2.33f, -2f)
    lineToRelative(2.33f, 2f)
    lineToRelative(2.34f, -2f)
    lineToRelative(2.33f, 2f)
    lineToRelative(2.33f, -2f)
    lineToRelative(2.34f, 2f)
    verticalLineTo(9f)
    arcToRelative(BODY_RADIUS, BODY_RADIUS, 0f, false, false, -BODY_RADIUS, -BODY_RADIUS)
    close()
    moveTo(8.2f, 10f)
    arcToRelative(EYE_RADIUS, EYE_RADIUS, 0f, true, false, EYE_DIAMETER, 0f)
    arcToRelative(EYE_RADIUS, EYE_RADIUS, 0f, true, false, -EYE_DIAMETER, 0f)
    close()
    moveTo(13.2f, 10f)
    arcToRelative(EYE_RADIUS, EYE_RADIUS, 0f, true, false, EYE_DIAMETER, 0f)
    arcToRelative(EYE_RADIUS, EYE_RADIUS, 0f, true, false, -EYE_DIAMETER, 0f)
    close()
}.build()
