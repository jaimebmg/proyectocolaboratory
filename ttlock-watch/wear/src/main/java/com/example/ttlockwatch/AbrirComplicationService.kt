package com.example.ttlockwatch

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService

/** Icono en la esfera del reloj: al tocarlo abre la app, que abre la puerta. */
class AbrirComplicationService : SuspendingComplicationDataSourceService() {

    private fun tap(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun build(type: ComplicationType): ComplicationData? {
        val desc = PlainComplicationText.Builder("Abrir puerta").build()
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_lock)).build()
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                PlainComplicationText.Builder("Abrir").build(), desc)
                .setMonochromaticImage(icon).setTapAction(tap()).build()
            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(icon, desc)
                .setTapAction(tap()).build()
            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest) = build(request.complicationType)
    override fun getPreviewData(type: ComplicationType) = build(type)
}
