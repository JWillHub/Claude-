package io.github.jwillhub.gallery

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Look(val name: String, val m: FloatArray)

private fun cm(vararg ops: android.graphics.ColorMatrix): FloatArray {
    val m = android.graphics.ColorMatrix()
    ops.forEach { m.postConcat(it) }
    return m.array.copyOf()
}
private fun sat(s: Float) = android.graphics.ColorMatrix().apply { setSaturation(s) }
private fun scale(r: Float, g: Float, b: Float, o: Float = 0f) = android.graphics.ColorMatrix(
    floatArrayOf(r, 0f, 0f, 0f, o, 0f, g, 0f, 0f, o, 0f, 0f, b, 0f, o, 0f, 0f, 0f, 1f, 0f),
)
private fun contrast(c: Float) = scale(c, c, c, 128f * (1 - c))

val Looks = listOf(
    Look("Original", cm()),
    Look("Vivid", cm(sat(1.4f), contrast(1.08f))),
    Look("Warm", cm(scale(1.08f, 1.0f, 0.86f, 6f))),
    Look("Cool", cm(scale(0.9f, 1.0f, 1.1f, 4f))),
    Look("Golden", cm(scale(1.1f, 1.02f, 0.8f, 8f), sat(1.1f))),
    Look("Fade", cm(contrast(0.82f), sat(0.75f), scale(1f, 1f, 1f, 14f))),
    Look("Mono", cm(sat(0f))),
    Look("Noir", cm(sat(0f), contrast(1.35f))),
)

/** Picture work for the editor: decoding at a safe size, turning, cutting, color, and saving a new copy. */
object Edit {
    fun decode(ctx: Context, uri: Uri, max: Int): Bitmap {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val sc = max.toFloat() / maxOf(w, h)
            if (sc < 1f) d.setTargetSize((w * sc).roundToInt().coerceAtLeast(1), (h * sc).roundToInt().coerceAtLeast(1))
        }
    }

    fun rotate(b: Bitmap, deg: Int): Bitmap =
        if (deg % 360 == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)

    fun cropped(b: Bitmap, r: Rect): Bitmap {
        val x = (r.left * b.width).roundToInt().coerceIn(0, b.width - 1)
        val y = (r.top * b.height).roundToInt().coerceIn(0, b.height - 1)
        val w = (r.width * b.width).roundToInt().coerceIn(1, b.width - x)
        val h = (r.height * b.height).roundToInt().coerceIn(1, b.height - y)
        return if (x == 0 && y == 0 && w == b.width && h == b.height) b else Bitmap.createBitmap(b, x, y, w, h)
    }

    fun scaled(b: Bitmap, max: Int): Bitmap {
        val sc = max.toFloat() / maxOf(b.width, b.height)
        return if (sc >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * sc).roundToInt().coerceAtLeast(1), (b.height * sc).roundToInt().coerceAtLeast(1), true)
    }

    /** One color recipe from the chosen look and the Light, Contrast and Color sliders (each -1..1). */
    fun matrix(look: FloatArray, light: Float, contrast: Float, color: Float): FloatArray {
        val m = android.graphics.ColorMatrix(look)
        val c = 1f + contrast * 0.5f
        val t = 128f * (1 - c) + light * 70f
        m.postConcat(android.graphics.ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
        m.postConcat(android.graphics.ColorMatrix().apply { setSaturation(1f + color) })
        return m.array.copyOf()
    }

    /** Builds a new copy from the original at up to 4096 px and adds it to Pictures/Gallery edits. The original stays as it is. */
    fun save(ctx: Context, item: Media, rotation: Int, crop: Rect, matrix: FloatArray): Uri {
        val big = decode(ctx, item.uri, 4096)
        val rot = rotate(big, rotation)
        if (rot !== big) big.recycle()
        val cut = cropped(rot, crop)
        val out = Bitmap.createBitmap(cut.width, cut.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(cut, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) })
        if (cut !== rot) cut.recycle()
        rot.recycle()
        val coords = Places.coords(ctx, item)

        val base = item.name.substringBeforeLast('.').ifBlank { "photo" }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${base}_edit_${System.currentTimeMillis()}.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Gallery edits")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IllegalStateException("Couldn't make the new file")
        try {
            cr.openOutputStream(uri)!!.use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            // keep when (and where) the original was taken, so the copy sits next to it
            runCatching {
                cr.openFileDescriptor(uri, "rw")!!.use { pfd ->
                    val ex = ExifInterface(pfd.fileDescriptor)
                    val d = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(item.taken))
                    ex.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, d)
                    ex.setAttribute(ExifInterface.TAG_DATETIME, d)
                    if (coords != null) ex.setLatLong(coords.first, coords.second)
                    ex.saveAttributes()
                }
            }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            runCatching { cr.delete(uri, null, null) }
            throw e
        } finally {
            out.recycle()
        }
    }

    /** Moves a corner (1 top-left, 2 top-right, 3 bottom-left, 4 bottom-right) or the whole box (5). nr = locked width/height in box units. */
    fun dragRect(r: Rect, mode: Int, dx: Float, dy: Float, nr: Float?): Rect {
        val minS = 0.08f
        if (mode == 5) {
            val l = (r.left + dx).coerceIn(0f, 1f - r.width)
            val t = (r.top + dy).coerceIn(0f, 1f - r.height)
            return Rect(l, t, l + r.width, t + r.height)
        }
        var l = r.left; var t = r.top; var rr = r.right; var b = r.bottom
        when (mode) {
            1 -> { l += dx; t += dy }
            2 -> { rr += dx; t += dy }
            3 -> { l += dx; b += dy }
            4 -> { rr += dx; b += dy }
        }
        l = l.coerceIn(0f, rr - minS); rr = rr.coerceIn(l + minS, 1f)
        t = t.coerceIn(0f, b - minS); b = b.coerceIn(t + minS, 1f)
        if (nr != null) {
            var w = rr - l
            var h = w / nr
            val maxH = if (mode <= 2) b else 1f - t
            if (h > maxH) { h = maxH; w = h * nr }
            if (mode == 1 || mode == 3) l = rr - w else rr = l + w
            if (mode <= 2) t = b - h else b = t + h
        }
        return Rect(l, t, rr, b)
    }

    fun aspectRect(w: Int, h: Int, ratio: Float?): Rect {
        if (ratio == null) return Rect(0f, 0f, 1f, 1f)
        val nr = ratio * h / w
        var rw = 1f
        var rh = rw / nr
        if (rh > 1f) { rh = 1f; rw = nr }
        val l = (1 - rw) / 2
        val t = (1 - rh) / 2
        return Rect(l, t, l + rw, t + rh)
    }
}

private val FULL = Rect(0f, 0f, 1f, 1f)

@Composable
fun EditorScreen(r: Route.Editor, vm: GalleryViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val src by produceState<Bitmap?>(null, r.item.id) {
        value = withContext(Dispatchers.IO) { runCatching { Edit.decode(ctx, r.item.uri, 2048) }.getOrNull() }
    }
    var tool by remember { mutableStateOf(r.tool) }
    var rotation by remember { mutableIntStateOf(0) }
    var crop by remember { mutableStateOf(FULL) }
    var ratio by remember { mutableStateOf<Float?>(null) }
    var ratioName by remember { mutableStateOf("Free") }
    var look by remember { mutableStateOf(Looks.first()) }
    var light by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(0f) }
    var color by remember { mutableFloatStateOf(0f) }
    var saving by remember { mutableStateOf(false) }

    val rotated = remember(src, rotation) { src?.let { Edit.rotate(it, rotation) } }
    val mini = remember(rotated) { rotated?.let { Edit.scaled(it, 220).asImageBitmap() } }
    val matrix = remember(look, light, contrast, color) { Edit.matrix(look.m, light, contrast, color) }
    val cf = remember(matrix) { ColorFilter.colorMatrix(ColorMatrix(matrix)) }
    val changed = rotation != 0 || crop != FULL || look !== Looks.first() || light != 0f || contrast != 0f || color != 0f

    Box(Modifier.fillMaxSize().background(Color.Black).blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (!saving) vm.back() }) { Icon(Icons.Filled.Close, "Cancel") }
                Text("Edit", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Button(
                    enabled = changed && !saving && src != null,
                    onClick = {
                        saving = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { runCatching { Edit.save(ctx, r.item, rotation, crop, matrix) }.isSuccess }
                            saving = false
                            vm.message = if (ok) "Saved a new copy. It's in the Gallery edits album." else "Couldn't save the copy"
                            if (ok) vm.back()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent, contentColor = OnAccent,
                        disabledContainerColor = CardC, disabledContentColor = Mute,
                    ),
                    modifier = Modifier.padding(end = 8.dp),
                ) { Text(if (saving) "Saving" else "Save copy", fontWeight = FontWeight.Bold) }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val bmp = rotated
                when {
                    src == null -> CircularProgressIndicator(color = Accent)
                    bmp == null -> Text("Couldn't open this picture", color = Mute)
                    tool == Tool.Crop -> CropView(bmp, crop, ratio, cf) { crop = it }
                    else -> {
                        val shown = remember(bmp, crop) { Edit.cropped(bmp, crop).asImageBitmap() }
                        Image(shown, null, colorFilter = cf, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(16.dp))
                    }
                }
            }

            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                when (tool) {
                    Tool.Adjust -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Adjuster("Light", light) { light = it }
                        Adjuster("Contrast", contrast) { contrast = it }
                        Adjuster("Color", color) { color = it }
                    }
                    Tool.Filters -> LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    ) {
                        items(Looks, key = { it.name }) { lk ->
                            val on = lk === look
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { look = lk }) {
                                Box(
                                    Modifier.size(68.dp).clip(RoundedCornerShape(10.dp)).background(CardC)
                                        .then(if (on) Modifier.border(2.dp, Accent, RoundedCornerShape(10.dp)) else Modifier),
                                ) {
                                    if (mini != null) Image(
                                        mini, lk.name, colorFilter = ColorFilter.colorMatrix(ColorMatrix(lk.m)),
                                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Text(lk.name, fontSize = 12.sp, color = if (on) Accent else Mute, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    Tool.Crop -> Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(onClick = { rotation = (rotation + 270) % 360; crop = FULL; ratio = null; ratioName = "Free" }) {
                            Icon(Icons.AutoMirrored.Filled.RotateLeft, "Turn left")
                        }
                        IconButton(onClick = { rotation = (rotation + 90) % 360; crop = FULL; ratio = null; ratioName = "Free" }) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, "Turn right")
                        }
                        listOf<Pair<String, Float?>>("Free" to null, "Square" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)
                            .forEach { (n, v) ->
                                Chip(n, ratioName == n) {
                                    ratioName = n; ratio = v
                                    val b = rotated
                                    if (b != null) crop = Edit.aspectRect(b.width, b.height, v)
                                }
                            }
                        TextButton(onClick = { crop = FULL; ratio = null; ratioName = "Free"; rotation = 0 }) { Text("Reset", color = Accent) }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp, top = 2.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Tool.entries.forEach { t ->
                    Text(
                        t.label,
                        Modifier.padding(horizontal = 6.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (t == tool) Accent else CardC).clickable { tool = t }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        color = if (t == tool) OnAccent else Ink,
                        fontWeight = if (t == tool) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Adjuster(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Mute, modifier = Modifier.width(72.dp))
        Slider(
            value = value, onValueChange = onChange, valueRange = -1f..1f,
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Card2),
            modifier = Modifier.weight(1f),
        )
        Text(
            (value * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }, fontSize = 12.sp, color = Mute,
            modifier = Modifier.width(40.dp).clickable { onChange(0f) },
        )
    }
}

@Composable
private fun CropView(bmp: Bitmap, rect: Rect, ratio: Float?, cf: ColorFilter, onChange: (Rect) -> Unit) {
    val img = remember(bmp) { bmp.asImageBitmap() }
    val cur by rememberUpdatedState(rect)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        val bw = constraints.maxWidth.toFloat()
        val bh = constraints.maxHeight.toFloat()
        val s = min(bw / bmp.width, bh / bmp.height)
        val dw = bmp.width * s
        val dh = bmp.height * s
        val ox = (bw - dw) / 2
        val oy = (bh - dh) / 2
        val nr: Float? = ratio?.let { it * bmp.height / bmp.width }
        val touch = with(density) { 40.dp.toPx() }
        Canvas(
            Modifier.fillMaxSize().pointerInput(bmp, ratio, dw, dh) {
                var mode = 0
                detectDragGestures(
                    onDragStart = { p ->
                        val r0 = cur
                        val l = ox + r0.left * dw; val t = oy + r0.top * dh; val rr = ox + r0.right * dw; val b = oy + r0.bottom * dh
                        val corners = listOf(Offset(l, t), Offset(rr, t), Offset(l, b), Offset(rr, b))
                        val i = corners.indexOfFirst { (it - p).getDistance() < touch }
                        mode = if (i >= 0) i + 1 else if (p.x in l..rr && p.y in t..b) 5 else 0
                    },
                    onDrag = { ch, d ->
                        ch.consume()
                        if (mode != 0) onChange(Edit.dragRect(cur, mode, d.x / dw, d.y / dh, nr))
                    },
                )
            },
        ) {
            drawImage(
                img,
                dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                colorFilter = cf,
                filterQuality = FilterQuality.Medium,
            )
            val l = ox + rect.left * dw; val t = oy + rect.top * dh; val rr = ox + rect.right * dw; val b = oy + rect.bottom * dh
            val shade = Color.Black.copy(alpha = 0.6f)
            drawRect(shade, Offset(ox, oy), Size(dw, t - oy))
            drawRect(shade, Offset(ox, b), Size(dw, oy + dh - b))
            drawRect(shade, Offset(ox, t), Size(l - ox, b - t))
            drawRect(shade, Offset(rr, t), Size(ox + dw - rr, b - t))
            drawRect(Color.White, Offset(l, t), Size(rr - l, b - t), style = Stroke(1.5.dp.toPx()))
            for (k in 1..2) {
                val x = l + (rr - l) * k / 3
                val y = t + (b - t) * k / 3
                drawLine(Color.White.copy(alpha = 0.35f), Offset(x, t), Offset(x, b), 1f)
                drawLine(Color.White.copy(alpha = 0.35f), Offset(l, y), Offset(rr, y), 1f)
            }
            val hl = 20.dp.toPx(); val sw = 4.dp.toPx()
            fun corner(x: Float, y: Float, sx: Float, sy: Float) {
                drawLine(Accent, Offset(x, y), Offset(x + hl * sx, y), sw)
                drawLine(Accent, Offset(x, y), Offset(x, y + hl * sy), sw)
            }
            corner(l, t, 1f, 1f); corner(rr, t, -1f, 1f); corner(l, b, 1f, -1f); corner(rr, b, -1f, -1f)
        }
    }
}
