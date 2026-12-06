package com.arcstream.studio.ui.model
enum class SceneSourceKind { SCREEN,CAMERA,IMAGE,VIDEO,CHAT,ALERT }
enum class BackgroundMode { SOLID, IMAGE }
class SceneBackground(val mode: BackgroundMode = BackgroundMode.SOLID)
class SceneLayer(val visible: Boolean = true, val kind: SceneSourceKind = SceneSourceKind.SCREEN)
class SceneAspect(val width: Int = 1920, val height: Int = 1080)
class SceneState(val aspect: SceneAspect = SceneAspect(), val background: SceneBackground = SceneBackground(), val sources: List<SceneLayer> = emptyList())
