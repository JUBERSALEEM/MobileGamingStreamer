package com.jubersaleem.mobilegamingstreamer.overlay

import android.graphics.drawable.GradientDrawable
import androidx.compose.ui.graphics.Color
import com.jubersaleem.mobilegamingstreamer.ClayDarkPalette

/** Floating-only design tokens. App appearance never overrides this gaming HUD. */
internal object ArcOverlayStyle {
    const val SURFACE = 0xF20B1020.toInt()
    const val WELL = 0xFF111727.toInt()
    const val TEXT = 0xFFF2F5FF.toInt()
    const val MUTED = 0xFFAFBED4.toInt()
    const val BLUE = 0xFF008FFF.toInt()
    const val EDGE = 0xFF314A70.toInt()
    const val LIVE = 0xFF28EB64.toInt()
    const val RED = 0xFFE93849.toInt()
    val palette = ClayDarkPalette.copy(isDark=true,
        surface=Color(SURFACE),surfaceDeep=Color(WELL),elevated=Color(0xFF242D46),inset=Color(WELL),
        text=Color(TEXT),muted=Color(MUTED),disabled=Color(MUTED),edge=Color(EDGE),
        primary=Color(BLUE),primaryInk=Color(BLUE),accent=Color(BLUE),secondary=Color(LIVE),danger=Color(RED),onPrimary=Color.White)
    fun surface(density:Float, active:Boolean=false, destructive:Boolean=false):GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, when {
            destructive -> intArrayOf(0xFFF04751.toInt(),0xFFBE2136.toInt())
            active -> intArrayOf(0xFF00BCF4.toInt(),0xFF0867F9.toInt())
            else -> intArrayOf(0xFF232D45.toInt(),0xFF151C2E.toInt())
        }).apply { cornerRadius=22*density;setStroke(maxOf(1,density.toInt()),if(active)0xFF3CD7FF.toInt() else EDGE) }
    fun panel(density:Float)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(SURFACE,0xF0080D1A.toInt())).apply{cornerRadius=24*density;setStroke(maxOf(1,density.toInt()),0xFF355C89.toInt())}
}
