package app.afterhours.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.jeffshee.visualizer.painters.Painter
import io.github.jeffshee.visualizer.painters.fft.FftBar
import io.github.jeffshee.visualizer.painters.fft.FftCLine
import io.github.jeffshee.visualizer.painters.fft.FftCWaveRgb
import io.github.jeffshee.visualizer.painters.fft.FftWave
import io.github.jeffshee.visualizer.utils.VisualizerHelper

/** A lifecycle-aware host for the original Apache-2.0 NextGenVisualizer painters. */
private class NextGenSpectrumView(context: Context): View(context) {
    var sessionId: Int = 0
        set(value) { if(field!=value) { field=value; failed=false; stopCapture(); startCapture() } }
    var playing: Boolean = false
        set(value) { if(field!=value) { field=value; if(value) startCapture() else stopCapture(); invalidate() } }
    var resumed: Boolean = true
        set(value) { if(field!=value) { field=value; if(value) startCapture() else stopCapture() } }
    var mode: String = "Circle RGB"
        set(value) { if(field!=value) { field=value; makePainter(); invalidate() } }
    var themeName: String = "Cyberpunk"
        set(value) { field=value; invalidate() }
    private var helper: VisualizerHelper? = null
    private var painter: Painter? = null
    private val centerPaint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var failed=false

    override fun onAttachedToWindow() { super.onAttachedToWindow(); startCapture() }
    override fun onDetachedFromWindow() { stopCapture(); super.onDetachedFromWindow() }
    private fun startCapture() {
        if(!isAttachedToWindow || !resumed || !playing || helper!=null || sessionId<=0 || failed) return
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) return
        helper=runCatching { VisualizerHelper(sessionId) }.getOrElse { failed=true; null }
        makePainter()
        invalidate()
    }
    private fun stopCapture() {
        helper?.let { runCatching { it.release() } }
        helper=null
    }
    private fun makePainter() {
        painter=when(mode) {
            "Bars" -> FftBar(Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeWidth=3f },
                startHz=40,endHz=2100,num=48,interpolator="li",ampR=.70f,side="ab")
            "Wave" -> FftWave(Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeWidth=3f },
                startHz=40,endHz=2100,num=72,interpolator="li",ampR=.60f,side="ab")
            "Aurora" -> FftCWaveRgb(startHz=40,endHz=2100,num=72,interpolator="li",power=false,radiusR=.35f,ampR=.42f)
            else -> FftCLine(Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; strokeWidth=2.2f; strokeCap=Paint.Cap.ROUND },
                startHz=40,endHz=2100,num=72,interpolator="li",power=false,radiusR=.33f,ampR=.55f)
        }
    }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val colors=if(themeName=="Minimalist Ivory") listOf(0xFF202330.toInt(),0xFF737782.toInt(),0xFFA3A6AE.toInt())
                   else listOf(0xFFEA47F5.toInt(),0xFF16EDDC.toInt(),0xFF7D76FF.toInt())
        centerPaint.color=colors[0];centerPaint.style=Paint.Style.FILL
        if(mode=="Circle RGB" || mode=="Aurora") canvas.drawCircle(width/2f,height/2f,12f*resources.displayMetrics.density,centerPaint)
        val source=helper;val draw=painter
        if(source!=null && draw!=null) {
            runCatching {
                // Sample the spectrum once and render colored passes from the same FFT data.
                draw.paint.color=colors[0]
                if(draw is FftCWaveRgb) draw.color=colors
                draw.calc(source)
                draw.draw(canvas,source)
                if(draw is FftCLine) {
                    canvas.save(); canvas.rotate(7f,width/2f,height/2f)
                    draw.paint.color=colors[1];draw.draw(canvas,source)
                    canvas.rotate(7f,width/2f,height/2f)
                    draw.paint.color=colors[2];draw.draw(canvas,source)
                    canvas.restore()
                }
            }.onFailure { stopCapture(); failed=true }
        }
        if(resumed && playing && helper!=null) postInvalidateDelayed(40L) // 25 FPS max, no idle GPU work.
    }
}

@Composable
fun NextGenVisualizerPanel(audioSessionId:Int,playing:Boolean,mode:String,themeName:String,modifier:Modifier=Modifier) {
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,_ -> resumed=lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted=it }
    if(!permitted) {
        Column(modifier,verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Let the visualizer react to the song",style=MaterialTheme.typography.titleMedium)
            Text("Android requires audio access for playback visualization. AfterHours does not record or save microphone audio.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick={ launcher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Enable audio visualizer") }
        }
    } else if(audioSessionId<=0) {
        Text("Waiting for the music player's audio session…",modifier=modifier,color=MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        // AndroidView is kept in Compose only while this screen/mode is visible.
        AndroidView(factory={ NextGenSpectrumView(it) },update={ view ->
            view.sessionId=audioSessionId
            view.themeName=themeName
            view.mode=mode
            view.playing=playing
            view.resumed=resumed
            view.invalidate()
        },modifier=modifier)
    }
}
