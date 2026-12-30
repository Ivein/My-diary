package dev.mydiary

import androidx.test.platform.app.InstrumentationRegistry
import dev.mydiary.data.remote.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.junit.Assert.*

class WebDavTest {
    @Test fun writeReadListAndRejectCorruption() {
        val source = java.io.File.createTempFile("mock", ".db", InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
        try {
            source.writeBytes(ByteArray(8192) { it.toByte() })
            val name = "Diary-1700000000000-${CopyNames.owner()}-${source.inputStream().use { it.transferChecked() }}.db"
            var data = byteArrayOf()
            var interrupted = false
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals("example.invalid", request.url.host)
                assertEquals(Credentials.basic("test","pass"), request.header("Authorization"))
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("mock")
                    .code(200).body("".toResponseBody())
                when (request.method) {
                    "PROPFIND" -> {
                        assertEquals("1", request.header("Depth"))
                        response.code(207).body("""<D:multistatus xmlns:D="DAV:"><D:response><D:href>/folder/$name</D:href></D:response><D:response><D:href>https://other.invalid/folder/$name</D:href></D:response></D:multistatus>""".toResponseBody())
                    }
                    "PUT" -> {
                        assertEquals("*", request.header("If-None-Match"))
                        val buffer = okio.Buffer()
                        request.body!!.writeTo(buffer)
                        data = buffer.readByteArray()
                    }
                    "GET" -> {
                        if (interrupted) throw java.io.IOException("Connection reset")
                        response.body(data.toResponseBody())
                    }
                    "DELETE" -> data = byteArrayOf()
                    else -> error("Unexpected request")
                }
                response.build()
            }.build()
            val store = DavStore(client, "https://example.invalid/folder", "test", "pass")
            val item = store.put(name, source)
            assertEquals(item, store.list().single())
            store.read(item)
            interrupted = true
            assertTrue(runCatching { store.read(item) }.isFailure)
            interrupted = false
            store.read(item)
            data[7] = 0
            assertTrue(runCatching { store.read(item) }.isFailure)
            store.remove(item)
            assertTrue(data.isEmpty())
        } finally { source.delete() }
    }
}
