import com.jubersaleem.mobilegamingstreamer.capture.OutputTransform
import com.jubersaleem.mobilegamingstreamer.capture.CaptureTextureTransform
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneTeardownLedger
import com.jubersaleem.mobilegamingstreamer.scene.SceneTeardownSteps
import java.io.File
import kotlin.math.abs

// Executes production pure-Kotlin sources. This is NOT Android/GPU execution.
fun main() {
    val sizes = listOf(3120 to 1440, 1440 to 3120, 2560 to 1440,
        1440 to 2560, 1920 to 1080, 1080 to 1920)
    val pans = listOf(-100, -75, -50, -25, 0, 25, 50, 75, 100)
    var count = 0
    for ((sw,sh) in sizes) for ((ow,oh) in sizes)
        for (mode in ScalingMode.values()) for (rotation in listOf(0,90,180,270))
            for (pan in pans) for (tilt in pans) {
                val p = (OutputTransform.resolve(sw,sh,ow,oh,mode,rotation,pan,tilt)
                    as OutputTransform.Result.Success).placement
                val d = p.destination
                check(d.width > 0 && d.height > 0)
                check(d.left >= 0 && d.top >= 0 && d.right <= ow && d.bottom <= oh)
                if (mode == ScalingMode.FIT) {
                    check(abs(d.width-ow) <= 1 || abs(d.height-oh) <= 1) {
                        "FIT unexpectedly shrank BOTH axes: $sw,$sh -> $ow,$oh : $p"
                    }
                } else check(d.left == 0 && d.top == 0 && d.width == ow && d.height == oh)
                val c = p.sourceCrop
                check(c.left >= 0 && c.top >= 0 && c.right <= sw && c.bottom <= sh)
                count++
            }
    println("PASS production OutputTransform: $count normal-phone/output cases; no tiny-both-axes viewport")
    for ((ow,oh) in listOf(2560 to 1440,1440 to 2560)) for (mode in ScalingMode.values()) {
        val p = (OutputTransform.resolve(3120,1440,ow,oh,mode) as OutputTransform.Result.Success).placement
        println("source=3120x1440 canvas=${ow}x$oh mode=$mode crop=${p.sourceCrop} viewport=${p.destination}")
    }
    val producer = FloatArray(16).also { for (i in 0..3) it[i*5]=1f }
    producer[5] = -1f; producer[13] = 1f // common OES vertical producer flip
    val out = FloatArray(16)
    CaptureTextureTransform.compose(out,producer,.25f,.2f,.5f,.6f)
    fun mapped(u:Float,v:Float) = (out[0]*u + out[4]*v + out[12]) to
        (out[1]*u + out[5]*v + out[13])
    val lower = mapped(0f,0f); val upper = mapped(1f,1f)
    check(abs(lower.first-.25f)<1e-6 && abs(lower.second-.8f)<1e-6)
    check(abs(upper.first-.75f)<1e-6 && abs(upper.second-.2f)<1e-6)
    println("PASS production CaptureTextureTransform: crop then producer, no compound scale in this fixture")
    // Read the shader's actual bitmap UV constant, not a corrected fixture.
    val source = File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt").readText()
    val body = Regex("private val QUAD_TEX_COORDS = floatArrayOf\\((.*?)\\)", RegexOption.DOT_MATCHES_ALL)
        .find(source)!!.groupValues[1]
    val uv = Regex("-?\\d+\\.\\d+f").findAll(body).map { it.value.dropLast(1).toFloat() }.toList()
    check(uv == listOf(0f,0f,1f,0f,0f,1f,1f,1f))
    val quadSource = File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/SceneTextLayer.kt").readText()
    check(quadSource.contains("nx(rectPx.left), ny(rectPx.bottom)"))
    check(quadSource.contains("nx(rectPx.left), ny(rectPx.top)"))
    val bitmapBody = Regex("private val BITMAP_TEX_COORDS = floatArrayOf\\((.*?)\\)", RegexOption.DOT_MATCHES_ALL)
        .find(source)!!.groupValues[1]
    val bitmapUv = Regex("-?\\d+\\.\\d+f").findAll(bitmapBody).map { it.value.dropLast(1).toFloat() }.toList()
    check(bitmapUv == listOf(0f,1f,1f,1f,0f,0f,1f,0f))
    check(source.substringAfter("private fun drawOverlaySlotLocked(").contains("val texCoords = bitmapTexCoordBuffer"))
    println("PASS bitmap UV separation: uploaded TOP row now sampled by TOP bitmap quad; OES/FBO UVs unchanged")
    // Fault injection: Android wrapper returns Unit after its GL wait expires.
    // Exercise the REAL production ledger, not an independently rewritten ledger.
    val ledger = SceneTeardownLedger()
    var eglStillAllocated = true
    var retries = 0
    val steps = SceneTeardownSteps({}, {}, {}, {
        retries++ // timeout/failure adapter returns without destroying EGL
    }, {}, {})
    ledger.runAll(steps)
    check(ledger.isComplete && eglStillAllocated)
    ledger.runAll(steps)
    check(retries == 1)
    println("REPRODUCED production teardown contract defect: complete=true with EGL action unacknowledged; retry suppressed")
    println("LIMIT: no physical producer matrix, EGL window size, intermediate frame or receiver decoder was measured here")
}
