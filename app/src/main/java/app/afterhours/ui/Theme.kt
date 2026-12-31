package app.afterhours.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.afterhours.data.UserSettings
import kotlinx.coroutines.delay

data class VisualStyle(
    val theme:String,val accent:Color,val second:Color,val background:Color,val surface:Color,
    val motion:Boolean,val intensity:Float,val compact:Boolean,val monochrome:Boolean,
    val randomGlitches:Boolean=false,val glitchFrequencyMilliHz:Long=370,
    val glitchDurationMs:Long=325,val glitchRandomnessPercent:Int=100,val glitchIntensity:Float=.45f
)
val LocalVisual=staticCompositionLocalOf { VisualStyle("Minimalist",Color(0xFFC8BDDB),Color(0xFF939DAF),Color(0xFF0D0F13),Color(0xFF191C22),false,.4f,false,false) }
val LocalAllowOnlineArtwork=staticCompositionLocalOf { true }

@Composable fun AfterHoursTheme(settings:UserSettings,content:@Composable ()->Unit) {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    fun systemAllowsMotion() = ValueAnimator.areAnimatorsEnabled() && !context.getSystemService(PowerManager::class.java).isPowerSaveMode
    var systemMotion by remember(context) { mutableStateOf(systemAllowsMotion()) }
    DisposableEffect(context,owner) {
        val receiver=object:BroadcastReceiver() { override fun onReceive(c:Context?,intent:Intent?) { systemMotion=systemAllowsMotion() } }
        ContextCompat.registerReceiver(context,receiver,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),ContextCompat.RECEIVER_NOT_EXPORTED)
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_RESUME) systemMotion=systemAllowsMotion() }
        owner.lifecycle.addObserver(observer)
        onDispose { context.unregisterReceiver(receiver); owner.lifecycle.removeObserver(observer) }
    }
    val base=when(settings.theme) {
        "Cyberpunk" -> VisualStyle(settings.theme,Color(0xFF7CE9E6),Color(0xFFDD81E5),Color(0xFF080E16),Color(0xFF14232D),true,settings.intensity,settings.compact,settings.monochrome)
        "Tokyo Ghoul" -> VisualStyle(settings.theme,Color(0xFFFF677C),Color(0xFFB7A1AE),Color(0xFF110B10),Color(0xFF251820),true,settings.intensity,settings.compact,settings.monochrome)
        "Minimalist Ivory" -> VisualStyle(settings.theme,Color(0xFF252936),Color(0xFF6C7180),Color(0xFFF7F7F5),Color.White,true,settings.intensity,settings.compact,false)
        else -> VisualStyle("Minimalist",Color(0xFFD5C8F8),Color(0xFF9FA9C7),Color(0xFF0B0C12),Color(0xFF1A1C28),true,settings.intensity,settings.compact,settings.monochrome)
    }
    val ivory=settings.theme=="Minimalist Ivory"
    val custom=if(settings.accent!=0L) Color(settings.accent.toInt()) else base.accent
    val readable=if(ivory && custom.luminance()>.4f) lerp(custom,Color.Black,.55f)
        else if(!ivory && custom.luminance()<.35f) lerp(custom,Color.White,.58f) else custom
    val visual=base.copy(
        accent=readable,background=if(settings.amoled && !ivory) Color.Black else base.background,
        motion=settings.effects && settings.intensity>0 && systemMotion && !settings.reducedMotion,
        randomGlitches=settings.randomGlitches,
        glitchFrequencyMilliHz=settings.glitchFrequencyMilliHz,
        glitchDurationMs=settings.glitchDurationMs,
        glitchRandomnessPercent=settings.glitchRandomnessPercent,
        glitchIntensity=settings.glitchIntensity
    )
    val typography=Typography().let { t ->
        val font=if(settings.theme=="Cyberpunk") FontFamily.Monospace else FontFamily.SansSerif
        val display=if(settings.theme=="Tokyo Ghoul") FontFamily.Serif else font
        t.copy(displayLarge=TextStyle(fontFamily=display,fontSize=52.sp,fontWeight=FontWeight.Medium,letterSpacing=(-2).sp),headlineLarge=TextStyle(fontFamily=display,fontSize=34.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-1).sp),headlineMedium=TextStyle(fontFamily=display,fontSize=28.sp,fontWeight=FontWeight.SemiBold),titleLarge=t.titleLarge.copy(fontFamily=display),labelSmall=t.labelSmall.copy(fontFamily=font,letterSpacing=1.sp),labelMedium=t.labelMedium.copy(fontFamily=font))
    }
    val shape=when(settings.theme) { "Cyberpunk"->4.dp; "Tokyo Ghoul"->10.dp; "Minimalist Ivory"->20.dp; else->24.dp }
    val foreground=if(ivory) Color(0xFF191D29) else Color(0xFFF0EDF4)
    val muted=if(ivory) Color(0xFF757A84) else Color(0xFFB8B5C0)
    val palette=if(ivory) lightColorScheme(primary=visual.accent,onPrimary=Color.White,secondary=visual.second,
        background=visual.background,onBackground=foreground,surface=visual.surface,onSurface=foreground,
        surfaceVariant=Color(0xFFEEEEF0),onSurfaceVariant=muted,outline=Color(0xFFC6C8CF),error=Color(0xFFBC3333))
    else darkColorScheme(primary=visual.accent,onPrimary=Color(0xFF1D1724),secondary=visual.second,
        background=visual.background,onBackground=foreground,surface=visual.surface,onSurface=foreground,
        surfaceVariant=visual.surface.copy(alpha=.92f),onSurfaceVariant=muted,outline=Color(0xFF514F59),error=Color(0xFFFFB4AB))
    CompositionLocalProvider(LocalVisual provides visual,LocalAllowOnlineArtwork provides !settings.offlineOnly) {
        MaterialTheme(colorScheme=palette,typography=typography,shapes=Shapes(extraSmall=RoundedCornerShape(shape/2),small=RoundedCornerShape(shape),medium=RoundedCornerShape(shape),large=RoundedCornerShape(shape),extraLarge=RoundedCornerShape(shape+6.dp)),content={ CompositionLocalProvider(LocalContentColor provides foreground,content=content) })
    }
}

/** Low-frequency ambient draw; only alive while the UI is resumed. No effects run in the service. */
@Composable fun Atmosphere(trigger:String,modifier:Modifier=Modifier) {
    val v=LocalVisual.current
    val pulse=remember { Animatable(0f) }
    var phase by remember { mutableFloatStateOf(0f) }
    val owner=LocalLifecycleOwner.current
    LaunchedEffect(trigger,v.theme,v.motion) {
        if(v.motion && trigger.isNotEmpty() && v.theme!="Minimalist") { pulse.snapTo(v.intensity); pulse.animateTo(0f,tween(450)) } else pulse.snapTo(0f)
    }
    LaunchedEffect(v.motion,v.theme,owner) {
        if(v.motion && v.theme=="Tokyo Ghoul") owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while(true) { phase=(phase+.003f)%1f; delay(90) }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        if(v.theme=="Cyberpunk") {
            for(y in 0..size.height.toInt() step 7) drawLine(v.second.copy(alpha=.022f),Offset(0f,y.toFloat()),Offset(size.width,y.toFloat()),1f)
            drawLine(v.accent.copy(alpha=.18f),Offset(size.width-18,0f),Offset(size.width-18,size.height*.3f),1f)
            if(pulse.value>0) for(i in 0..4) {
                val y=size.height*(.13f+i*.17f)
                drawRect(if(i%2==0) Color(0xFF8BB7C3).copy(alpha=pulse.value*.16f) else Color(0xFFC17687).copy(alpha=pulse.value*.12f),Offset(if(i%2==0) 0f else size.width*.4f,y),androidx.compose.ui.geometry.Size(size.width*.65f,2f+i))
            }
        } else if(v.theme=="Tokyo Ghoul") {
            drawCircle(Brush.radialGradient(listOf(Color(0xFF6B2434).copy(alpha=.17f),Color.Transparent)),size.width*.75f,Offset(size.width*.95f,size.height*.3f))
            for(i in 0..8) {
                val x=size.width*((i*.137f+.11f)%1f)
                val y=size.height*((i*.191f+phase)%1f)
                drawCircle(Color(0xFFB34A5F).copy(alpha=.15f+(.15f*(i%3))),1.5f+(i%3),Offset(x,y))
            }
            if(pulse.value>0) drawCircle(v.accent.copy(alpha=pulse.value*.07f),size.width*(1-pulse.value),Offset(size.width*.8f,size.height*.2f))
        }
    }
}
