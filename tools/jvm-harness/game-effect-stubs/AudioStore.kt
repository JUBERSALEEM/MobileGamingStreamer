package com.jubersaleem.mobilegamingstreamer.capture
object AudioStudioStore {
    var settings = AudioStudioSettings()
    var attached = false; var hasMicrophone = false; var hasGame = false
    var nativeAec = false; var nativeNs = false
    var detail = ""; var masterPeak = 0f; var clipCount = 0L
}
