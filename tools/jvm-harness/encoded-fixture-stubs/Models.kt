package com.arcstream.studio.ui.model
enum class SceneSourceKind { SCREEN }
data class SceneLayer(val id:String,val label:String,val kind:SceneSourceKind,val x:Float,val y:Float,val w:Float,val h:Float)
data class SceneState(val id:String,val name:String,val sources:List<SceneLayer>)
