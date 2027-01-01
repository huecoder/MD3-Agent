package dev.huecoder.md3agent.feature.recap

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Share
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.files.ViewableFile
import dev.huecoder.md3agent.data.recap.RecapNumbers
import dev.huecoder.md3agent.ui.files.shareFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

@Composable
fun CardPage(state: RecapState) {
    val stats = state.stats ?: return
    val palette = LocalRecapPalette.current
    val tone = palette.main
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Box(Modifier.place(MARGIN, 88, CONTENT, 580).rise(60, distance = 96.dp, fromScale = 0.92f)) {
        Box(
            Modifier.fillMaxSize()
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                .clip(RoundedCornerShape(40.dp))
                .background(tone.container),
        ) {
            Wide(stringResource(R.string.recap_card_title, stats.season.year.toString()).uppercase(), 250, 24, 24, 280, 64, tone.ink)
            RecapBot(
                tone, 164, 180, 172,
                onCard = true,
                at = 350,
                glances = listOf(ToUser(350), Glance(4_200, 114, 632)),
                wanderAfter = 5_400,
            )
            val facts = buildList {
                add(RecapNumbers.short(stats.tokens) to stringResource(R.string.recap_card_tokens))
                add(RecapNumbers.short(stats.agentMessages) to stringResource(R.string.recap_card_replies))
                if (stats.deeds.files > 0) add(RecapNumbers.short(stats.deeds.files) to pluralStringResource(R.plurals.recap_files, stats.deeds.files))
                else add(RecapNumbers.short(stats.userMessages) to stringResource(R.string.recap_card_messages))
                add(RecapNumbers.short(stats.days) to stringResource(R.string.recap_card_days))
            }
            facts.forEachIndexed { index, (number, label) ->
                val x = 24 + index % 2 * 148
                val y = 276 + index / 2 * 108
                Wide(number, 500 + index * 90, x, y, 132, 60, tone.ink)
                Label(label, tone.ink, Modifier.place(x, y + 66, 140, 26).rise(560 + index * 90), size = 19, smallest = 12)
            }
            CardNote(24, 172, stringResource(R.string.recap_card_type), state.story?.type ?: stringResource(state.kind.title), tone.ink)
            CardNote(206, 108, stringResource(R.string.recap_card_made), stringResource(R.string.app_name), tone.ink)
        }
    }
    BigButton(stringResource(R.string.recap_share), 1_100, onClick = {
        scope.launch {
            val picture = layer.picture(palette.background)
            val file = withContext(Dispatchers.IO) { context.recapFile(picture, stats.season.year) } ?: return@launch context.fail()
            context.shareFiles(listOf(ViewableFile(file, file.name, PNG)))
        }
    }, tone = tone, icon = MaterialSymbols.Rounded.Share, width = 208)
    Box(
        Modifier.place(232, BUTTON_TOP, 112, BUTTON_HEIGHT).rise(1_100, distance = 60.dp).clip(CircleShape).background(palette.chip).clickable {
            scope.launch {
                val picture = layer.picture(palette.background)
                val saved = withContext(Dispatchers.IO) { context.saveToGallery(picture, stats.season.year) }
                if (saved) Toast.makeText(context, R.string.recap_saved, Toast.LENGTH_SHORT).show() else context.fail()
            }
        },
        contentAlignment = Alignment.Center,
    ) { Label(stringResource(R.string.recap_save), tone.text, Modifier.padding(horizontal = 10.dp), size = 20, smallest = 11) }
}

@Composable
private fun CardNote(x: Int, width: Int, label: String, value: String, color: Color) {
    Box(Modifier.place(x, 488, width, 72).rise(900), contentAlignment = Alignment.BottomStart) {
        Column {
            Label(label, color, size = 17, smallest = 12, weight = FontWeight.Medium)
            Label(value, color, size = 19, smallest = 14, lines = 2, weight = FontWeight.ExtraBold)
        }
    }
}

private suspend fun GraphicsLayer.picture(background: Color): Bitmap {
    val card = toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    val margin = card.width / CARD_MARGIN_SHARE
    val picture = Bitmap.createBitmap(card.width + margin * 2, card.height + margin * 2, Bitmap.Config.ARGB_8888)
    Canvas(picture).apply {
        drawColor(background.toArgb())
        drawBitmap(card, margin.toFloat(), margin.toFloat(), null)
    }
    return picture
}

private fun Context.recapFile(picture: Bitmap, year: Int): File? = try {
    File(cacheDir, "exports").apply { mkdirs() }.resolve("md3-agent-$year.png").also { file -> file.outputStream().use { picture.writePng(it) } }
} catch (e: IOException) {
    Log.w(TAG, "Recap card was not written", e)
    null
}

private fun Context.saveToGallery(picture: Bitmap, year: Int): Boolean {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "md3-agent-$year.png")
        put(MediaStore.Images.Media.MIME_TYPE, PNG)
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MD3 Agent")
    }
    return try {
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        contentResolver.openOutputStream(uri)?.use { picture.writePng(it) } != null
    } catch (e: IOException) {
        Log.w(TAG, "Recap card was not saved", e)
        false
    }
}

private fun Bitmap.writePng(output: OutputStream) {
    compress(Bitmap.CompressFormat.PNG, FULL_QUALITY, output)
}

private fun Context.fail() = Toast.makeText(this, R.string.files_error_share, Toast.LENGTH_SHORT).show()

private const val TAG = "RecapCard"
private const val PNG = "image/png"
private const val FULL_QUALITY = 100
private const val CARD_MARGIN_SHARE = 12
