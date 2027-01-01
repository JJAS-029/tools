@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.jjas.tools.phone.ui

import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape

/** The Material 3 Expressive shapes themselves (MaterialShapes), no longer drawn by hand. */
object M3Shapes {
    val Cookie9: Shape @Composable get() = MaterialShapes.Cookie9Sided.toShape()
    val Cookie12: Shape @Composable get() = MaterialShapes.Cookie12Sided.toShape()
    val Clover: Shape @Composable get() = MaterialShapes.Clover4Leaf.toShape()
    val Sunny: Shape @Composable get() = MaterialShapes.Sunny.toShape()
}
