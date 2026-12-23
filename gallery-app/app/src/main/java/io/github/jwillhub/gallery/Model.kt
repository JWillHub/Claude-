package io.github.jwillhub.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.location.Geocoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.BaseColumns
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** One photo or video from the phone's own media library (Android's MediaStore). */
data class Media(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    val taken: Long,        // ms
    val size: Long,         // bytes
    val width: Int,
    val height: Int,
    val duration: Long,     // ms, videos only
    val bucketId: Long,
    val bucket: String,
    val path: String,
    val mime: String,
    val expires: Long = 0L, // ms, Recycle bin only
)

enum class Access { None, Partial, Full }

object Repo {
    private val files: Uri get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
    private val images: Uri get() = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    private val videos: Uri get() = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    val watchUri: Uri get() = files

    private val proj = arrayOf(
        BaseColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.DATE_EXPIRES,
        MediaStore.MediaColumns.ORIENTATION,
    )

    /** Every photo and video, newest first. With [trashed], only what's in Android's trash (our Recycle bin). */
    fun load(ctx: Context, trashed: Boolean): List<Media> {
        val img = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val vid = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN ($img,$vid)")
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val out = ArrayList<Media>()
        try {
            ctx.contentResolver.query(files, proj, args, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(BaseColumns._ID)
                val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val iBucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val iExp = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)
                val iOr = c.getColumnIndexOrThrow(MediaStore.MediaColumns.ORIENTATION)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val video = c.getInt(iType) == vid
                    var taken = c.getLong(iTaken)
                    if (taken <= 0) taken = c.getLong(iMod) * 1000
                    if (taken <= 0) taken = c.getLong(iAdded) * 1000
                    var w = c.getInt(iW)
                    var h = c.getInt(iH)
                    val o = c.getInt(iOr)
                    if (!video && (o == 90 || o == 270)) { val t = w; w = h; h = t }
                    out += Media(
                        id = id,
                        uri = ContentUris.withAppendedId(if (video) videos else images, id),
                        isVideo = video,
                        name = c.getString(iName) ?: "",
                        taken = taken,
                        size = c.getLong(iSize),
                        width = w, height = h,
                        duration = c.getLong(iDur),
                        bucketId = c.getLong(iBucket),
                        bucket = c.getString(iBucketName) ?: "",
                        path = c.getString(iPath) ?: "",
                        mime = c.getString(iMime) ?: "",
                        expires = c.getLong(iExp) * 1000,
                    )
                }
            }
        } catch (e: Exception) {
            // no access yet, or the library is busy: show what we have
        }
        out.sortByDescending { it.taken }
        return out
    }

    /** Android's own "Move to trash?" box. Items stay 30 days, then Android removes them. */
    fun trashSender(ctx: Context, items: List<Media>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(ctx.contentResolver, items.map { it.uri }, trash).intentSender

    /** Android's own "Delete permanently?" box. */
    fun deleteSender(ctx: Context, items: List<Media>): IntentSender =
        MediaStore.createDeleteRequest(ctx.contentResolver, items.map { it.uri }).intentSender

    /** Sets of exact copies: same size and shape first, then the same bytes at the start of the file. */
    fun duplicates(ctx: Context, items: List<Media>): List<List<Media>> {
        val candidates = items.filter { it.size > 0 }
            .groupBy { Triple(it.size, it.width, it.height) }
            .values.filter { it.size > 1 }
        val out = ArrayList<List<Media>>()
        for (g in candidates) {
            g.groupBy { quickHash(ctx, it) }.forEach { (k, l) -> if (k != null && l.size > 1) out += l.sortedBy { it.taken } }
        }
        return out.sortedByDescending { it.first().size * (it.size - 1) }
    }

    private fun quickHash(ctx: Context, m: Media): String? = try {
        ctx.contentResolver.openInputStream(m.uri)?.use { s ->
            val md = MessageDigest.getInstance("MD5")
            val buf = ByteArray(65536)
            var total = 0
            while (total < 262144) {
                val n = s.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
                total += n
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) { null }
}

/** Where a photo or video was taken, from its own location data (if the camera saved one). */
object Places {
    private val cache = ConcurrentHashMap<Long, String>()

    fun lookup(ctx: Context, m: Media): String? {
        cache[m.id]?.let { return it.ifEmpty { null } }
        val ll = coords(ctx, m)
        val name = if (ll == null) "" else geocode(ctx, ll.first, ll.second) ?: "%.4f, %.4f".format(Locale.US, ll.first, ll.second)
        cache[m.id] = name
        return name.ifEmpty { null }
    }

    fun coords(ctx: Context, m: Media): Pair<Double, Double>? = try {
        if (m.isVideo) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, m.uri)
                parseIso6709(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
            } finally { r.release() }
        } else {
            val u = try { MediaStore.setRequireOriginal(m.uri) } catch (e: Exception) { m.uri }
            val ll = try {
                ctx.contentResolver.openInputStream(u)?.use { ExifInterface(it).latLong }
            } catch (e: SecurityException) {
                ctx.contentResolver.openInputStream(m.uri)?.use { ExifInterface(it).latLong }
            }
            ll?.let { it[0] to it[1] }?.takeIf { it.first != 0.0 || it.second != 0.0 }
        }
    } catch (e: Exception) { null }

    private fun parseIso6709(s: String?): Pair<Double, Double>? {
        if (s == null) return null
        val m = Regex("([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)").find(s) ?: return null
        return (m.groupValues[1].toDoubleOrNull() ?: return null) to (m.groupValues[2].toDoubleOrNull() ?: return null)
    }

    @Suppress("DEPRECATION")
    private fun geocode(ctx: Context, lat: Double, lon: Double): String? = try {
        if (!Geocoder.isPresent()) null
        else Geocoder(ctx, Locale.US).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { a ->
            listOfNotNull(a.locality ?: a.subAdminArea, a.adminArea?.let { st -> STATES[st] ?: st })
                .joinToString(", ").ifEmpty { null }
        }
    } catch (e: Exception) { null }

    private val STATES = mapOf(
        "Alabama" to "AL", "Alaska" to "AK", "Arizona" to "AZ", "Arkansas" to "AR", "California" to "CA",
        "Colorado" to "CO", "Connecticut" to "CT", "Delaware" to "DE", "Florida" to "FL", "Georgia" to "GA",
        "Hawaii" to "HI", "Idaho" to "ID", "Illinois" to "IL", "Indiana" to "IN", "Iowa" to "IA",
        "Kansas" to "KS", "Kentucky" to "KY", "Louisiana" to "LA", "Maine" to "ME", "Maryland" to "MD",
        "Massachusetts" to "MA", "Michigan" to "MI", "Minnesota" to "MN", "Mississippi" to "MS", "Missouri" to "MO",
        "Montana" to "MT", "Nebraska" to "NE", "Nevada" to "NV", "New Hampshire" to "NH", "New Jersey" to "NJ",
        "New Mexico" to "NM", "New York" to "NY", "North Carolina" to "NC", "North Dakota" to "ND", "Ohio" to "OH",
        "Oklahoma" to "OK", "Oregon" to "OR", "Pennsylvania" to "PA", "Rhode Island" to "RI", "South Carolina" to "SC",
        "South Dakota" to "SD", "Tennessee" to "TN", "Texas" to "TX", "Utah" to "UT", "Vermont" to "VT",
        "Virginia" to "VA", "Washington" to "WA", "West Virginia" to "WV", "Wisconsin" to "WI", "Wyoming" to "WY",
        "District of Columbia" to "DC",
    )
}

/** Favorites, hidden items and share history, kept on the phone. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("gallery", Context.MODE_PRIVATE)
    private fun ids(k: String): Set<Long> = p.getStringSet(k, emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
    private fun putIds(k: String, s: Set<Long>) = p.edit().putStringSet(k, s.map { it.toString() }.toSet()).apply()
    fun favorites() = ids("fav")
    fun setFavorites(s: Set<Long>) = putIds("fav", s)
    fun hidden() = ids("hidden")
    fun setHidden(s: Set<Long>) = putIds("hidden", s)
    fun shares(): List<Long> = p.getString("shares", "")!!.split(",").mapNotNull { it.toLongOrNull() }
    fun setShares(l: List<Long>) = p.edit().putString("shares", l.take(400).joinToString(",")).apply()
}

// ---------- words and numbers ----------

private val zone: ZoneId get() = ZoneId.systemDefault()
fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

fun dayLabel(d: LocalDate, today: LocalDate = LocalDate.now(zone)): String {
    val days = ChronoUnit.DAYS.between(d, today)
    return when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days in 2L..6L -> d.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US))
        d.year == today.year -> d.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
        else -> d.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
    }
}

private val whenFmt = DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.US)
private val whenYearFmt = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy · h:mm a", Locale.US)
fun whenLong(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(zone)
    return t.format(if (t.year == LocalDate.now(zone).year) whenFmt else whenYearFmt)
}

private val searchFmt = DateTimeFormatter.ofPattern("MMMM MMM yyyy EEEE d", Locale.US)
fun searchText(m: Media): String {
    val d = Instant.ofEpochMilli(m.taken).atZone(zone).format(searchFmt)
    val kind = if (m.isVideo) "video videos movie" else "photo photos picture pictures"
    val shot = if (isScreenshot(m)) " screenshot screenshots" else ""
    return "${m.name} ${m.bucket} ${m.path} $d $kind$shot".lowercase(Locale.US)
}

fun isScreenshot(m: Media) = m.bucket.contains("screenshot", true) || m.path.contains("screenshot", true)

private val receivedWords = listOf(
    "download", "whatsapp", "messag", "telegram", "snapchat", "instagram", "facebook", "signal",
    "bluetooth", "discord", "received", "textra", "reddit", "quick share", "nearby share",
)
fun isReceived(m: Media): Boolean {
    val s = (m.bucket + " " + m.path).lowercase(Locale.US)
    return receivedWords.any { s.contains(it) }
}

fun fmtSize(b: Long): String = when {
    b >= 1_000_000_000L -> "%.1f GB".format(Locale.US, b / 1e9)
    b >= 1_000_000L -> "%.1f MB".format(Locale.US, b / 1e6)
    b >= 1_000L -> "${(b / 1e3).roundToInt()} KB"
    else -> "$b B"
}

fun fmtDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun megapixels(m: Media): String? {
    if (m.width <= 0 || m.height <= 0) return null
    val mp = m.width.toLong() * m.height / 1e6
    return if (mp >= 1) "${mp.roundToInt()} MP" else "%.1f MP".format(Locale.US, mp)
}

fun daysLeft(m: Media): String {
    if (m.expires <= 0) return ""
    val d = ((m.expires - System.currentTimeMillis()) / 86_400_000.0).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(0)
    return if (d == 1) "1 day" else "$d days"
}
