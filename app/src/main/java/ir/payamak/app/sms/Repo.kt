package ir.payamak.app.sms

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import ir.payamak.app.App
import ir.payamak.app.data.SmsEntity
import ir.payamak.app.data.BlockRule
import ir.payamak.app.data.RuleKind
import ir.payamak.app.data.SmsType
import ir.payamak.app.data.Status
import ir.payamak.app.data.ThreadPref
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/** نوشتن/خواندن در Provider سیستم؛ فقط وقتی برنامه «پیش‌فرض پیامک» باشد مجاز است. */
object Sys {
    fun isDefault(ctx: Context): Boolean =
        try { Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName } catch (e: Exception) { false }

    fun insert(ctx: Context, address: String, body: String, date: Long, dateSent: Long, read: Boolean, type: Int, sub: Int): Long =
        try {
            val cv = ContentValues().apply {
                put("address", address); put("body", body); put("date", date); put("date_sent", dateSent)
                put("read", if (read) 1 else 0); put("seen", if (read) 1 else 0); put("type", type)
                if (sub >= 0) put("sub_id", sub)
            }
            ContentUris.parseId(ctx.contentResolver.insert(Telephony.Sms.CONTENT_URI, cv)!!)
        } catch (e: Exception) { -1L }

    fun updateSms(ctx: Context, id: Long, type: Int?, status: Int?) {
        try {
            val cv = ContentValues()
            type?.let { cv.put("type", it) }
            status?.let { cv.put("status", it) }
            if (cv.size() > 0) ctx.contentResolver.update(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), cv, null, null)
        } catch (_: Exception) {}
    }

    fun markRead(ctx: Context, ids: List<Long>) {
        try {
            ids.chunked(500).forEach {
                val cv = ContentValues().apply { put("read", 1); put("seen", 1) }
                ctx.contentResolver.update(Telephony.Sms.CONTENT_URI, cv, "_id IN (${it.joinToString(",")})", null)
            }
        } catch (_: Exception) {}
    }

    fun deleteSms(ctx: Context, ids: List<Long>) {
        try { ids.chunked(500).forEach { ctx.contentResolver.delete(Telephony.Sms.CONTENT_URI, "_id IN (${it.joinToString(",")})", null) } } catch (_: Exception) {}
    }

}

object Repo {
    suspend fun markRead(app: App, key: String) {
        val dao = app.db.smsDao()
        val ids = dao.unreadProviderIds(key)
        dao.markRead(key)
        dao.clearUnread(key)
        if (ids.isNotEmpty() && Sys.isDefault(app)) Sys.markRead(app, ids)
    }

    suspend fun markAllRead(app: App) {
        val dao = app.db.smsDao()
        val ids = dao.allUnreadProviderIds()
        dao.markAllRead()
        dao.clearUnreadAll()
        if (ids.isNotEmpty() && Sys.isDefault(app)) Sys.markRead(app, ids)
    }

    private fun removeFromProvider(app: App, pids: List<Long>) {
        if (pids.isEmpty() || !Sys.isDefault(app)) return
        Sys.deleteSms(app, pids.filter { it > 0 })
    }

    suspend fun deleteMessage(app: App, m: SmsEntity) {
        m.providerId?.let { removeFromProvider(app, listOf(it)) }
        app.db.smsDao().deleteById(m.id)
        app.db.noteDao().delete(m.id)
        ConvIndex.refresh(app, listOf(m.normalized))
    }

    /** افزودن شماره به لیست سفید: حتی اگر قاعده‌ای آن را مسدود کند، پیامک‌هایش دریافت می‌شود. */
    suspend fun whitelist(app: App, address: String) {
        val key = Phone.normalize(address)
        app.db.blockDao().insert(
            BlockRule(pattern = address, kind = RuleKind.WHITELIST, note = "لیست سفید")
        )
        app.db.smsDao().unblockThread(key)
        ConvIndex.refresh(app, listOf(key))
    }

    /** حذف یکجای همه پیامک‌های مسدودشده (از داخل برنامه و در صورت پیش‌فرض بودن، از خود گوشی). */
    suspend fun deleteAllBlocked(app: App): Int {
        val dao = app.db.smsDao()
        val pids = dao.blockedProviderIds()
        if (pids.isNotEmpty() && Sys.isDefault(app)) Sys.deleteSms(app, pids.filter { it > 0 })
        val n = pids.size
        dao.deleteBlockedAll()
        dao.deleteBlockedConvs()
        return n
    }

    suspend fun deleteThread(app: App, key: String) {
        val dao = app.db.smsDao()
        removeFromProvider(app, dao.providerIdsFor(key))
        dao.deleteThread(key)
        dao.deleteConvAll(key)
    }

    suspend fun setPinned(app: App, key: String, v: Boolean) {
        val p = app.db.extraDao().pref(key) ?: ThreadPref(key)
        app.db.extraDao().setPref(p.copy(pinned = v))
    }

    suspend fun setArchived(app: App, key: String, v: Boolean) {
        val p = app.db.extraDao().pref(key) ?: ThreadPref(key)
        app.db.extraDao().setPref(p.copy(archived = v))
    }

    suspend fun setFavorite(app: App, key: String, v: Boolean) {
        val p = app.db.extraDao().pref(key) ?: ThreadPref(key)
        app.db.extraDao().setPref(p.copy(favorite = v))
    }
}

/** پشتیبان‌گیری و بازیابی پیامک‌ها (JSON). */
object Backup {
    suspend fun export(app: App, uri: Uri): Int {
        var count = 0
        val out = app.contentResolver.openOutputStream(uri) ?: return 0
        JsonWriter(OutputStreamWriter(out, Charsets.UTF_8)).use { w ->
            w.setIndent(" ")
            w.beginObject(); w.name("version").value(1L); w.name("messages"); w.beginArray()
            var after = 0L
            while (true) {
                val chunk = app.db.smsDao().backupChunk(after, 500)
                if (chunk.isEmpty()) break
                chunk.forEach {
                    w.beginObject()
                    w.name("address").value(it.address); w.name("body").value(it.body); w.name("date").value(it.date)
                    w.name("type").value(it.type.toLong()); w.name("read").value(it.read); w.name("sub").value(it.subId.toLong())
                    w.endObject(); count++
                }
                after = chunk.last().id
            }
            w.endArray(); w.endObject()
        }
        return count
    }

    suspend fun restore(app: App, uri: Uri): Int {
        val dao = app.db.smsDao()
        val matcher = BlockMatcher(app.db.blockDao().enabled())
        val isDef = Sys.isDefault(app)
        var added = 0
        val keys = HashSet<String>()
        val input = app.contentResolver.openInputStream(uri) ?: return 0
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() != "messages") { r.skipValue(); continue }
                r.beginArray()
                while (r.hasNext()) {
                    var a = ""; var b = ""; var d = 0L; var t = 1; var rd = true; var sub = -1
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "address" -> a = r.nextString(); "body" -> b = r.nextString(); "date" -> d = r.nextLong()
                        "type" -> t = r.nextInt(); "read" -> rd = r.nextBoolean(); "sub" -> sub = r.nextInt()
                        else -> r.skipValue()
                    }
                    r.endObject()
                    val n = Phone.normalize(a)
                    if (dao.exists(n, d, t, b) > 0) continue
                    val pid = if (isDef) Sys.insert(app, a, b, d, d, rd, if (t == SmsType.SENT) 2 else 1, sub) else -1L
                    val id = dao.insert(
                        SmsEntity(
                            providerId = pid.takeIf { it > 0 }, address = a, normalized = n, body = b, date = d, type = t,
                            read = rd, status = if (t == SmsType.SENT) Status.SENT else Status.NONE, subId = sub,
                            isBlocked = t == SmsType.INBOX && matcher.isBlocked(a, b)
                        )
                    )
                    if (id > 0) { added++; keys += n }
                }
                r.endArray()
            }
            r.endObject()
        }
        ConvIndex.refresh(app, keys)
        return added
    }
}
