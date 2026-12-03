package com.jjas.tools.wear.battery

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.longBuzz

/**
 * Bici Kit: maintenance by real km (odometer from rides and trips) and today's
 * checklist. Zero cost: it only computes when the screen is open.
 */
@Composable
fun BikeKitScreen() {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { KitRepo.init(ctx) }
    val odo = bikeOdo(BattRepo.bike)

    ToolList { spec ->
        header(spec, "Bici Kit")
        info(spec, "${fmtKm(odo)} km", "Odómetro · rodadas y viajes")

        header(spec, "Mantenimiento")
        KitRepo.parts.forEach { p ->
            val s = partState(p, odo)
            action(spec, p.name, "${fmtLeft(s)} · cada ${p.every} km",
                if (s.due) Icons.Rounded.Warning else Icons.Rounded.Build,
                if (s.due) Tone.FILLED else Tone.TONAL,
                // Long press = done (a tap alone could mark it by accident).
                onLongClick = {
                    KitRepo.service(p.id, odo)
                    longBuzz(ctx)
                    Toast.makeText(ctx, "${p.name}: hecho", Toast.LENGTH_SHORT).show()
                },
            ) {
                Toast.makeText(ctx, "Mantén presionado al terminarlo", Toast.LENGTH_SHORT).show()
            }
        }

        header(spec, "Antes de salir")
        val checks = KitRepo.checks
        CHECK_ITEMS.forEachIndexed { i, name ->
            val ok = i in checks
            action(spec, name, if (ok) "Listo" else "Toca para marcar",
                if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                if (ok) Tone.FILLED else Tone.VARIANT) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                KitRepo.toggleCheck(i)
                if (KitRepo.checks.size == CHECK_ITEMS.size) longBuzz(ctx)
            }
        }
        info(spec,
            if (checks.size == CHECK_ITEMS.size) "¡Listo para rodar!" else "${checks.size} de ${CHECK_ITEMS.size}",
            "Se reinicia cada día")
    }
}
