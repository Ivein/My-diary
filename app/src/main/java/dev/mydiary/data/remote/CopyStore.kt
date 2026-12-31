package dev.mydiary.data.remote

import dev.mydiary.tr
import dev.mydiary.data.local.BackupMeter

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Xml
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.*
import java.security.MessageDigest
import java.util.UUID

enum class Destination(private val caption: () -> String) { CLOUD({ tr("Облачная папка", "Cloud folder") }), DAV({ "WebDAV" }), LOCAL({ tr("Папка на устройстве", "Device folder") });

    val title get() = caption()
}
data class CopyItem(val name: String, val id: String, val time: Long, val owner: String, val digest: String)

internal object CopyNames {
    private val pattern = Regex("""Diary-(\d{13})-([a-f0-9]{12})-([a-f0-9]{64})\.(?:db|mydiary)""")
    fun owner() = UUID.randomUUID().toString().replace("-", "").take(12)
    fun parse(name: String, id: String): CopyItem? {
        val (time, owner, hash) = pattern.matchEntire(name)?.destructured ?: return null
        return CopyItem(name, id, time.toLong(), owner, hash)
    }
    fun expired(items: List<CopyItem>, owner: String, keep: Int, protectedNames: Set<String> = emptySet()) =
        items.filter { it.owner == owner }.distinctBy { it.id }.sortedByDescending { it.time }.drop(keep).filterNot { it.name in protectedNames }
}

internal fun InputStream.transferChecked(output: OutputStream? = null, total: Long = 0, space: File? = null): String {
    val meter = BackupMeter.stage(if (output == null) tr("Проверка файла", "Checking file") else tr("Получение копии", "Downloading backup"))
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var size = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        size += n
        require(size <= dev.mydiary.data.local.BackupCrypto.MAX_BYTES)
        if (space != null && size % 4194304L < n) dev.mydiary.data.local.requireSpace(space, 4194304L)
        meter.update(size, total)
        digest.update(buffer, 0, n)
        output?.write(buffer, 0, n)
    }
    require(size >= 4096) { tr("Копия неполная", "Incomplete backup") }
    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
}

internal interface CopyStore {
    fun enhanced(item: CopyItem): Boolean
    fun list(): List<CopyItem>
    fun put(name: String, source: File): CopyItem
    fun read(item: CopyItem, output: OutputStream? = null)
    fun remove(item: CopyItem)
}

internal class TreeStore(private val resolver: ContentResolver, private val tree: Uri) : CopyStore {
    override fun enhanced(item: CopyItem) =
        dev.mydiary.data.export.BackupHeader.read(resolver, Uri.parse(item.id)).enhanced

    private val root = DocumentsContract.getTreeDocumentId(tree)
    fun writableName(): String {
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val columns = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS)
        return checkNotNull(resolver.query(folder, columns, null, null, null)).use { cursor ->
            check(cursor.moveToFirst() && cursor.getInt(1) and Document.FLAG_DIR_SUPPORTS_CREATE != 0) {
                tr("Нет права создавать файлы в этой папке", "Cannot create files in this folder")
            }
            cursor.getString(0).orEmpty().take(80)
        }
    }
    override fun list(): List<CopyItem> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        return checkNotNull(resolver.query(children, columns, null, null, null)) { tr("Папка недоступна", "Folder unavailable") }.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                    CopyNames.parse(c.getString(1).orEmpty(), uri.toString())?.let { add(it) }
                }
            }
        }
    }
    override fun put(name: String, source: File): CopyItem {
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val uri = checkNotNull(DocumentsContract.createDocument(resolver, folder, "application/octet-stream", name))
        try {
            checkNotNull(resolver.openOutputStream(uri, "w")).use { out -> source.inputStream().use { BackupMeter.stage(tr("Запись файла", "Writing file")).copy(it, out, source.length()) } }
            return requireNotNull(CopyNames.parse(name, uri.toString()))
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
    }
    override fun read(item: CopyItem, output: OutputStream?) {
        val hash = checkNotNull(resolver.openInputStream(Uri.parse(item.id))).use { it.transferChecked(output) }
        check(hash == item.digest) { tr("Контрольная сумма файла не совпадает", "File checksum mismatch") }
    }
    override fun remove(item: CopyItem) { check(DocumentsContract.deleteDocument(resolver, Uri.parse(item.id))) }
}

internal fun webDavFolder(address: String): HttpUrl {
    val url = address.trim().toHttpUrlOrNull()
    require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null) { tr("Укажите адрес папки https:// без пароля и параметров", "Enter an https:// folder URL without passwords or parameters") }
    return if (url.encodedPath.endsWith('/')) url else url.newBuilder().addPathSegment("").build()
}

internal class DavStore(http: OkHttpClient, address: String, user: String, password: String) : CopyStore {
    private val folder = webDavFolder(address)
    private val client = http.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val auth = Credentials.basic(user, password, Charsets.UTF_8)
    private fun request(name: String? = null): Request.Builder {
        val url = if (name == null) folder else folder.newBuilder().addPathSegment(name).build()
        return Request.Builder().url(url).header("Authorization", auth)
    }
    override fun enhanced(item: CopyItem): Boolean {
        require(CopyNames.parse(item.name, item.id) == item)
        return run(request(item.name).header("Range", "bytes=0-50").get()).use { response ->
            val body = requireNotNull(response.body)
            val size = if (response.code == 206) response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                else body.contentLength().takeIf { it > 0 }
            dev.mydiary.data.export.BackupHeader.inspect(item.name, size, body.byteStream()).enhanced
        }
    }
    private val syncName = "QuietPages-sync-v1.db"

    fun fetchSync(target: File): String {
        return run(request(syncName).get()).use { response ->
            val tag = response.header("ETag")
            check(tag != null && tag.startsWith('"') && tag.endsWith('"') && tag.length > 2) {
                tr("Сервер не вернул строгий ETag. Для синхронизации нужен другой WebDAV.", "Server did not provide a strong ETag. Choose another WebDAV server for sync.")
            }
            target.outputStream().use {
                requireNotNull(response.body).byteStream().transferChecked(it, space = target.parentFile)
            }
            tag
        }
    }

    fun publishSync(source: File, previous: String?) {
        val digest = source.inputStream().use { it.transferChecked() }
        if (previous == null) {
            client.newCall(request(syncName).get().build()).execute().use {
                check(it.code == 404) { tr("Не удалось создать файл. Если обмен уже настроен, введите код связи.", "Could not create file. Enter your link code if sync is already set up.") }
            }
        }
        val update = request(syncName)
        if (previous == null) update.header("If-None-Match", "*") else update.header("If-Match", previous)
        run(update.put(source.asRequestBody("application/octet-stream".toMediaType()))).close()
        run(request(syncName).get()).use { response ->
            val tag = response.header("ETag")
            check(tag != null && tag.startsWith('"') && tag.endsWith('"') && tag.length > 2) {
                tr("Сервер не вернул строгий ETag. Сохраните код и проверьте настройки сервера.", "Missing strong ETag. Save the code and check server settings.")
            }
            check(requireNotNull(response.body).byteStream().transferChecked() == digest) {
                tr("Серверная версия изменилась. Повторите синхронизацию.", "Server version changed. Sync again.")
            }
        }
    }

    private fun run(builder: Request.Builder): Response {
        val response = client.newCall(builder.build()).execute()
        if (response.isSuccessful) return response
        response.close()
        error(when (response.code) {
            401, 403 -> tr("Проверьте логин, пароль приложения и доступ к папке", "Check username, app password and folder permissions")
            404, 409 -> tr("Папка или копия не найдена. Укажите существующую папку", "Folder or backup missing. Choose an existing folder.")
            412 -> tr("Файл уже существует или изменён другим устройством. Для подключения введите код, для повторного обмена запустите синхронизацию ещё раз.", "File already exists or another device changed it. Enter the code to link or retry sync.")
            507 -> tr("На сервере нет свободного места", "Server out of space")
            in 300..399 -> tr("Укажите конечный HTTPS-адрес папки без перенаправлений", "Enter the final HTTPS folder URL without redirects")
            else -> tr("Ошибка WebDAV (HTTP ${response.code})", "WebDAV error (HTTP ${response.code})")
        })
    }
    override fun list(): List<CopyItem> {
        val body = """<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())
        return run(request().header("Depth", "1").method("PROPFIND", body)).use { response ->
            check(response.code == 207) { tr("Сервер не поддерживает WebDAV", "Server does not support WebDAV") }
            val parser = Xml.newPullParser()
            parser.setInput(requireNotNull(response.body).byteStream(), null)
            val found = mutableListOf<CopyItem>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                if (parser.depth == 1) check(parser.name == "multistatus") { tr("Неожиданный ответ WebDAV", "Unexpected WebDAV response") }
                if (parser.name != "href" || parser.depth != 3) continue
                val url = folder.resolve(parser.nextText().trim()) ?: continue
                val name = url.pathSegments.last()
                if (url != folder.newBuilder().addPathSegment(name).build()) continue
                CopyNames.parse(name, name)?.let { found.add(it) }
            }
            found.distinctBy { it.id }
        }
    }
    override fun put(name: String, source: File): CopyItem {
        val meter = BackupMeter.stage(tr("Отправка", "Uploading"))
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = source.length()
            override fun writeTo(sink: okio.BufferedSink) {
                source.inputStream().use { meter.copy(it, sink.outputStream(), source.length()) }
            }
        }
        run(request(name).header("If-None-Match", "*").put(body)).close()
        return requireNotNull(CopyNames.parse(name, name))
    }
    override fun read(item: CopyItem, output: OutputStream?) {
        val actual = run(request(item.name).get()).use { requireNotNull(it.body).let { body -> body.byteStream().transferChecked(output, body.contentLength()) } }
        check(actual == item.digest) { tr("Контрольная сумма копии на сервере не совпадает", "Backup checksum mismatch on server") }
    }
    override fun remove(item: CopyItem) { run(request(item.name).delete()).close() }
}
