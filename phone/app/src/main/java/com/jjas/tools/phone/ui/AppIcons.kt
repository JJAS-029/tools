package com.jjas.tools.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Accounts and categories keep an emoji as their key (that's what Gestor's import and older data have),
 * but they're drawn as Material icons inside Material 3 Expressive shapes, like the rest of the app.
 */
object AppIcons {
    private val MAP: Map<String, ImageVector> = mapOf(
        "🍔" to Icons.Rounded.Fastfood, "☕" to Icons.Rounded.LocalCafe, "🛒" to Icons.Rounded.ShoppingCart, "🍎" to Icons.Rounded.LocalGroceryStore,
        "🚇" to Icons.Rounded.Subway, "🚕" to Icons.Rounded.LocalTaxi, "🚲" to Icons.Rounded.PedalBike, "🚗" to Icons.Rounded.DirectionsCar,
        "🏠" to Icons.Rounded.Home, "💡" to Icons.Rounded.Lightbulb, "📱" to Icons.Rounded.PhoneAndroid, "🌐" to Icons.Rounded.Language,
        "👕" to Icons.Rounded.Checkroom, "👟" to Icons.Rounded.DirectionsRun, "🎬" to Icons.Rounded.Movie, "🎵" to Icons.Rounded.MusicNote,
        "🎮" to Icons.Rounded.SportsEsports, "🏋️" to Icons.Rounded.FitnessCenter, "❤️" to Icons.Rounded.Favorite, "💊" to Icons.Rounded.Medication,
        "🎓" to Icons.Rounded.School, "🐾" to Icons.Rounded.Pets, "🎁" to Icons.Rounded.CardGiftcard, "✈️" to Icons.Rounded.Flight,
        "🔧" to Icons.Rounded.Build, "📦" to Icons.Rounded.Inventory2, "🧽" to Icons.Rounded.CleaningServices, "💼" to Icons.Rounded.Work,
        "📈" to Icons.Rounded.TrendingUp, "🏦" to Icons.Rounded.AccountBalance, "💳" to Icons.Rounded.CreditCard, "💵" to Icons.Rounded.Payments,
        "↩️" to Icons.Rounded.Undo, "⋯" to Icons.Rounded.MoreHoriz, "👛" to Icons.Rounded.AccountBalanceWallet, "💜" to Icons.Rounded.CreditCard,
        "🟢" to Icons.Rounded.Circle, "🔷" to Icons.Rounded.Diamond, "📲" to Icons.Rounded.Smartphone, "🐷" to Icons.Rounded.Savings,
        "🔒" to Icons.Rounded.Lock, "🪙" to Icons.Rounded.Toll, "🕯️" to Icons.Rounded.Whatshot, "🛋️" to Icons.Rounded.Chair,
        "🧸" to Icons.Rounded.ChildCare, "🏙️" to Icons.Rounded.LocationCity, "🛵" to Icons.Rounded.DeliveryDining,
        "👨‍👩‍👧" to Icons.Rounded.FamilyRestroom, "💐" to Icons.Rounded.LocalFlorist, "📍" to Icons.Rounded.Place,
        "💕" to Icons.Rounded.VolunteerActivism, "🏛️" to Icons.Rounded.AccountBalance, "🪂" to Icons.Rounded.Paragliding,
        "🅿️" to Icons.Rounded.Payment, "💷" to Icons.Rounded.CurrencyPound, "💰" to Icons.Rounded.AttachMoney, "🔁" to Icons.Rounded.SwapHoriz,
    )

    fun of(key: String): ImageVector? = MAP[key]
}

/** Text on the pastel colors of categories and accounts (they're light in both themes). */
val OnPastel = Color(0xFF1D1B20)

/** An icon inside a shape: the look of every icon in the app. */
@Composable
fun ShapeIcon(icon: ImageVector, shape: Shape, bg: Color, fg: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.52f))
    }
}

/** A category's or account's icon (by its emoji key); an unknown emoji is shown as it is. */
@Composable
fun Glyph(key: String, shape: Shape, bg: Color, fg: Color = OnPastel, size: Dp = 40.dp) {
    val icon = AppIcons.of(key)
    if (icon != null) ShapeIcon(icon, shape, bg, fg, size)
    else Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) { Text(key, fontSize = (size.value * 0.45f).sp) }
}
