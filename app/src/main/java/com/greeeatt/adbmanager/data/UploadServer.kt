package com.greeeatt.adbmanager.data

import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID

class UploadServer(
    port: Int = 8080,
    private val onUpload: suspend (File) -> String
) : NanoHTTPD("0.0.0.0", port) {

    private val token = UUID.randomUUID().toString().replace("-", "")
    val securePath: String get() = "/" + token

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri.orEmpty()
        if (path == securePath && session.method == Method.GET) {
            return newFixedLengthResponse(
                Response.Status.OK,
                "text/html; charset=utf-8",
                uploadPage()
            )
        }
        if (path == securePath + "/upload" && session.method == Method.POST) {
            var uploaded: File? = null
            return try {
                val files = HashMap<String, String>()
                session.parseBody(files)
                val tempPath = files["postData"]
                    ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Пустая загрузка")
                uploaded = File(tempPath)
                require(uploaded.isFile && uploaded.length() > 0) { "Пустой файл" }
                val name = URLDecoder.decode(
                    session.parameters["name"]?.firstOrNull().orEmpty(),
                    StandardCharsets.UTF_8.name()
                )
                require(name.endsWith(".apk", true) || name.endsWith(".apks", true) || name.endsWith(".xapk", true)) {
                    "Разрешены только .apk, .apks и .xapk"
                }
                val response = runBlocking {
                    withTimeout(300_000) { onUpload(requireNotNull(uploaded)) }
                }
                newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", response)
            } catch (failure: Exception) {
                newFixedLengthResponse(
                    Response.Status.INTERNAL_ERROR,
                    "text/plain; charset=utf-8",
                    failure.message ?: "Ошибка загрузки"
                )
            } finally {
                uploaded?.delete()
            }
        }
        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
    }

    private fun uploadPage(): String = """
        <!doctype html><html lang="ru"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1"><title>Android ADB Manager</title>
        <style>
        body{font:16px system-ui;background:#10131a;color:#edf1f8;padding:24px}
        main{max-width:680px;margin:6vh auto;background:#1a202b;border-radius:22px;padding:28px}
        #drop{border:2px dashed #6f91c8;border-radius:18px;padding:42px 18px;text-align:center;margin:24px 0}
        #drop.over{background:#26364e}button{background:#8db6ff;color:#081529;border:0;border-radius:12px;padding:12px 18px;font-weight:700}
        #status{white-space:pre-wrap;overflow-wrap:anywhere}
        </style></head><body><main><h1>Установка APK по Wi‑Fi</h1>
        <p>Выберите APK или перетащите файл. Смартфон должен быть подключён к ADB.</p>
        <div id="drop">Перетащите сюда .apk, .apks или .xapk<br><br><button id="pick">Выбрать файл</button></div>
        <input id="file" type="file" accept=".apk,.apks,.xapk" hidden><p id="status">Ожидание файла…</p>
        <script>
        const drop=document.querySelector('#drop'), input=document.querySelector('#file'), status=document.querySelector('#status');
        document.querySelector('#pick').onclick=()=>input.click();
        input.onchange=()=>input.files[0]&&upload(input.files[0]);
        ['dragenter','dragover'].forEach(e=>drop.addEventListener(e,x=>{x.preventDefault();drop.classList.add('over')}));
        ['dragleave','drop'].forEach(e=>drop.addEventListener(e,x=>{x.preventDefault();drop.classList.remove('over')}));
        drop.addEventListener('drop',e=>{const f=e.dataTransfer.files[0];if(f)upload(f)});
        async function upload(f){status.textContent='Загрузка '+f.name+'…';try{
          const r=await fetch('$securePath/upload?name='+encodeURIComponent(f.name),{method:'POST',body:f});
          status.textContent=await r.text();if(!r.ok)status.textContent='Ошибка: '+status.textContent;
        }catch(e){status.textContent='Ошибка: '+e}}
        </script></main></body></html>
    """.trimIndent()
}
