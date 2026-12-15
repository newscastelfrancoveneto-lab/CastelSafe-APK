package io.github.andreadp271.castelsafe.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.github.andreadp271.castelsafe.data.Config
import kotlinx.serialization.json.JsonObject

/** Link d'invito di una squadra: lo stesso che genera la pagina web (aperto dal browser entra da solo). */
internal fun linkInvito(codice: String) = Config.SQUADRE_API.removeSuffix("api/") + "?codice=" + codice

/** Codice della squadra da un QR: il link d'invito (?codice=…) oppure il codice da solo, come sul web. */
internal fun codiceDaQr(testo: String): String? {
    val t = testo.trim()
    runCatching { Uri.parse(t).getQueryParameter("codice") }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it.trim().uppercase() }
    return t.takeIf { Regex("^[A-Za-z0-9]{6}$").matches(it) }?.uppercase()
}

/** Cerca un QR in una foto (screenshot dell'invito ricevuto in chat o per email). Null se non c'è. */
internal fun leggiQrDaFoto(ctx: Context, uri: Uri): String? {
    val bmp = runCatching {
        if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val lato = maxOf(info.size.width, info.size.height)
            if (lato > 1600) d.setTargetSampleSize(lato / 1600 + 1)
        } else ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull() ?: return null
    val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
    val src = RGBLuminanceSource(bmp.width, bmp.height, px)
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    return runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), hints).text }.getOrNull()
        ?: runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src.invert())), hints).text }.getOrNull()
}

/** QR in bianco e nero, un pixel per modulo: si ingrandisce senza sfocare con FilterQuality.None. */
internal fun qrBitmap(testo: String): Bitmap {
    val m = QRCodeWriter().encode(testo, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2))
    val px = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun QrImmagine(testo: String, modifier: Modifier = Modifier) {
    val img = remember(testo) { qrBitmap(testo).asImageBitmap() }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(8.dp)) {
        Image(img, "QR d'invito", Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
    }
}

/** Codice grande, da dettare al telefono. */
@Composable
internal fun CodiceGrande(codice: String) =
    Text(codice, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = 6.sp, textAlign = TextAlign.Center)

/** Invito di una squadra: QR da far inquadrare al caposquadra, codice da dettare, condivisione del link. */
internal fun invitoQr(em: Em, s: JsonObject) = em.mostra { chiudi ->
    val ctx = LocalContext.current
    val codice = s.s("codice")
    AlertDialog(
        onDismissRequest = chiudi, title = { Text("Invito · ${s.nome()}") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Muted("Fai inquadrare il QR al caposquadra dall'app o dalla fotocamera: entra subito, senza password.")
                Spacer(Modifier.height(12.dp))
                QrImmagine(linkInvito(codice), Modifier.size(220.dp))
                Spacer(Modifier.height(12.dp))
                Muted("Oppure detta il codice:")
                CodiceGrande(codice)
            }
        },
        confirmButton = { TextButton({ condividiInvito(ctx, s) }) { Text("Condividi") } },
        dismissButton = { TextButton(chiudi) { Text("Chiudi") } },
    )
}

internal fun condividiInvito(ctx: Context, s: JsonObject) {
    share(ctx, "CastelSafe · gestione emergenze\nSquadra: ${s.nome()}\nCodice di accesso: ${s.s("codice")}\nOppure apri: ${linkInvito(s.s("codice"))}")
}

/** Avviso di una nuova richiesta (COC) o di un nuovo messaggio (squadra): vibrazione e suono di notifica, come il "bip" del web. */
internal fun suonaAvviso(ctx: Context) {
    runCatching {
        val vib = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 200), -1))
    }
    runCatching { RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() }
}
