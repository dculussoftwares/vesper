@file:Suppress("MagicNumber")

package com.dculus.vesper.core.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The two role icons (24dp, 1.8 stroke like the v5 set); the stroke colour is a placeholder, callers tint them. */
object RoleIcons {
    /** A person: "my phone". */
    val person: ImageVector by lazy {
        stroked(
            "rolePerson",
            "M12 4.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 0 0 0-7.2zM4.5 20c.8-3.6 3.8-5.6 7.5-5.6s6.7 2 7.5 5.6",
        )
    }

    /** A phone with a small figure on it: "my child's phone". */
    val phone: ImageVector by lazy {
        stroked(
            "rolePhone",
            "M9.5 2.5h5A2.5 2.5 0 0 1 17 5v14a2.5 2.5 0 0 1-2.5 2.5h-5A2.5 2.5 0 0 1 7 19V5a2.5 2.5 0 0 1 2.5-2.5z" +
                "M12 8.2a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4zM9.4 16.2c.4-1.4 1.4-2.1 2.6-2.1s2.2.7 2.6 2.1",
        )
    }

    private fun stroked(
        name: String,
        pathData: String,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}
