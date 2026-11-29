package elearning.media.video

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.any
import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.put
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import org.springframework.test.context.DynamicPropertyRegistry
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

// el doble del trabajador de render (render-worker/src/server.mjs) de las pruebas de la API: un WireMock que contesta como el
// trabajador sin renderizar nada, ni Remotion ni Chromium. Lo usan VideoRenderApiTest y la unidad de demostración
// (DemoUnitFlow). Un render que cuadra con su guion (stubRender) lleva su duración y sus subtítulos; los bytes del MP4 son
// siempre los de VIDEO, con la salida real de ffprobe de un H.264 de 1280x720 a 30 fps sin audio (RenderedVideoCheckTest)
object RenderWorkerDouble {
    // el secreto compartido con el trabajador (lms.render.worker-token), 32 caracteres o más
    const val TOKEN = "a-shared-secret-for-the-render-worker-tests"

    val VIDEO = "a fake mp4: the worker double never renders".toByteArray()
    val SUBTITLES = "WEBVTT\n".toByteArray()
    val VIDEO_SHA256 = sha256(VIDEO)
    val SUBTITLES_SHA256 = sha256(SUBTITLES)

    private val FFPROBE =
        JsonMapper.builder().build().readTree(RenderWorkerDouble::class.java.getResource("/render/ffprobe/ok.json")!!.readText()).also {
            (it.get("format") as ObjectNode).put("size", VIDEO.size.toString())
        }

    // el informe del trabajador para un vídeo de esa duración con esos subtítulos
    fun report(
        seconds: Int = 3,
        subtitles: ByteArray = SUBTITLES,
    ): String {
        val ffprobe = FFPROBE.deepCopy()
        val duration = String.format(Locale.ROOT, "%.6f", seconds.toDouble())
        (ffprobe.get("format") as ObjectNode).put("duration", duration)
        (ffprobe.get("streams").get(0) as ObjectNode).put("duration", duration)
        return """
            {
              "trabajo": "ignored",
              "video": {"archivo": "video.mp4", "sha256": "$VIDEO_SHA256", "bytes": ${VIDEO.size}},
              "subtitulos": {"archivo": "subtitulos.vtt", "sha256": "${sha256(subtitles)}", "bytes": ${subtitles.size}},
              "duracionSegundos": $seconds,
              "salida": {"resolucion": "1280x720", "fps": 30},
              "ffprobe": $ffprobe,
              "versiones": {"trabajador": "0.1.0", "remotion": "4.0.540"},
              "milisegundos": 1500
            }
            """.trimIndent()
    }

    // el informe de un vídeo de 3 s sin subtítulos: el guion validos/minimo.json de render-worker/schema/ejemplos
    val REPORT = report()

    val server: WireMockServer by lazy {
        WireMockServer(options().bindAddress("127.0.0.1").dynamicPort()).also { server ->
            server.start()
            Runtime.getRuntime().addShutdownHook(Thread { server.stop() })
        }
    }

    // para el @DynamicPropertySource de cada clase que enciende el render
    fun register(registry: DynamicPropertyRegistry) {
        registry.add("lms.render.worker-url") { "http://127.0.0.1:${server.port()}" }
    }

    // vacía el doble y deja lo de siempre: cada render, el informe de REPORT (tardando eso), los dos archivos y el borrado
    fun reset(delayMillis: Int = 0) {
        server.resetAll()
        server.stubFor(
            put(urlPathMatching("/renders/[0-9a-f-]+")).atPriority(5).willReturn(aResponse().withStatus(200).withBody(REPORT).withFixedDelay(delayMillis)),
        )
        server.stubFor(get(urlPathMatching("/renders/[0-9a-f-]+/video\\.mp4")).willReturn(aResponse().withStatus(200).withBody(VIDEO)))
        server.stubFor(get(urlPathMatching("/renders/[0-9a-f-]+/subtitulos\\.vtt")).willReturn(aResponse().withStatus(200).withBody(SUBTITLES)))
        server.stubFor(delete(urlPathMatching("/renders/[0-9a-f-]+")).willReturn(aResponse().withStatus(204)))
        server.stubFor(any(anyUrl()).atPriority(10).willReturn(aResponse().withStatus(404)))
    }

    // el render del trabajo id, como lo haría el trabajador con su guion: de esa duración y con esos subtítulos
    fun stubRender(
        id: String,
        seconds: Int,
        subtitles: ByteArray,
    ) {
        server.stubFor(put(urlPathEqualTo("/renders/$id")).atPriority(1).willReturn(aResponse().withStatus(200).withBody(report(seconds, subtitles))))
        server.stubFor(get(urlPathEqualTo("/renders/$id/subtitulos.vtt")).atPriority(1).willReturn(aResponse().withStatus(200).withBody(subtitles)))
    }

    fun sha256(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}
