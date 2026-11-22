package com.jubersaleem.mobilegamingstreamer.studio.home

/**
 * R2 narrow callback bundle for Scenes Home. The old page fanned 69
 * parameters through every level; home screens take this bundle
 * plus data, and the shell builds it from [StudioActions].
 */
data class SceneHomeActions(
    val onOpenEditor: (String) -> Unit = {},
    val onCreateScene: () -> Unit = {},
    val onCreateSceneFromTemplate: (String) -> Unit = { _ -> },
    val onActiveScene: (String) -> Unit = {},
    val onDuplicateScene: (String) -> Unit = {},
    val onDeleteScene: (String) -> Unit = {},
    val onRenameScene: (String, String) -> Unit = { _, _ -> },
    val onSelectCollection: (String) -> Unit = {},
    val onCreateCollection: () -> Unit = {},
    val onDeleteCollection: (String) -> Unit = {},
    val onRenameCollection: (String, String) -> Unit = { _, _ -> },
    val onAddSceneToActiveCollection: (String) -> Unit = {},
    val onRemoveSceneFromActiveCollection: (String) -> Unit = {},
    val onExportStudio: () -> Unit = {},
    val onImportStudio: () -> Unit = {}
)
