package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
import com.jubersaleem.mobilegamingstreamer.destinations.*
import com.jubersaleem.mobilegamingstreamer.studio.accounts.YouTubeDualVerticalSection

/** One source-labelled step at a time; saved, selected and encoder-prepared are distinct evidence. */
@Composable
internal fun StartupPipelineDialog(state: StudioUiState, actions: StudioActions) {
    StartupGuideContent(state, actions)
}

@Composable
private fun StartupGuideContent(state: StudioUiState, actions: StudioActions) {
    val p = LocalMgsPalette.current
    val stage = state.startupStage
    val setup = StartupGuide.isSetup(stage)
    val terminal = stage in listOf("ERROR", "STOPPED", "LIVE", "PARTIAL")
    var editRtmp by remember { mutableStateOf<CustomRtmpDestination?>(null) }
    var addingRtmp by remember { mutableStateOf(false) }
    if (addingRtmp || editRtmp != null) {
        RtmpDestinationDialog(editRtmp, editRtmp?.id?.let { state.customDestinationKeys[it] } == true,
            { addingRtmp = false; editRtmp = null }, actions.onAddCustomDestination,
            actions.onUpdateCustomDestination, actions.onDeleteCustomDestination)
    }
    val problem = when(stage) {
        "DESTINATIONS" -> state.goLiveBlockReason
        "SCENES" -> state.startupReview.sceneBlockReason
        "METADATA" -> BroadcastMetadata.validate(state.broadcastMetadata)
        "OUTPUT" -> state.goLiveBlockReason ?: BroadcastMetadata.validate(state.broadcastMetadata) ?: state.startupReview.blockReason ?: state.startupReview.pictureBlock(state.visualMode,state.visualCustom)
        else -> null // A later step must remain reachable to repair an incompatible profile.
    }
    val title = if(setup) StartupGuide.label(stage, state.streamingMode) else when(stage) {
        "LIVE" -> "Service reports live · verify receivers"
        "PARTIAL" -> "Partly live · check every platform"
        "ERROR" -> "Startup needs attention"
        "STOPPED" -> "Startup / stream stopped"
        else -> "Startup checkpoint · ${stage.replace('_',' ')}"
    }
    Dialog(onDismissRequest = actions.onDismissStartupGuide,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ClaySurface(modifier = Modifier.padding(12.compactSpace).widthIn(max=560.dp).fillMaxWidth().heightIn(max=720.dp),
            shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.Lavender) {
            Column(Modifier.padding(18.compactSpace), verticalArrangement=Arrangement.spacedBy(12.compactSpace)) {
                Text("BROADCAST STARTUP",color=p.muted,fontSize=10.compactSp,fontWeight=FontWeight.Bold)
                Text(title,color=p.text,fontSize=19.compactSp,fontWeight=FontWeight.Bold)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(12.compactSpace)) {
                    Text(
                        if (state.streamingMode == StreamingMode.AUTO)
                            "Platforms → Broadcast info → Orientation → Scene layouts → Verify → Consent → Encoder → Connection"
                        else
                            "Platforms → Broadcast info → Orientation → Scene layouts → Resolution → Frame rate → Video bitrate → Picture & audio → Verify → Consent → Encoder → Connection",
                        color=p.muted,fontSize=11.compactSp,lineHeight=17.compactLineSp)
                    if(setup) {
                        Text(if(state.streamingMode == StreamingMode.AUTO)
                            "Smart Auto searches the full profile ladder against encoder evidence and verified safety limits. A short upload sample on the validated default network may inform the aggregate bitrate budget, including on metered mobile data. It does not test your selected destination or receiver playback, and is not a sustained measurement. Saved resolution/FPS stay unchanged, and explicit bitrate limits still apply."
                            else "Saved values are configuration only. Selected values reflect the current device/mode. Prepared values appear only after the service acknowledges an encoder.",
                            color=p.muted,fontSize=12.compactSp)
                        if(state.streamingMode == StreamingMode.AUTO) Text("Smart Auto may send at most 256 KiB of generated test bytes per check to Cloudflare on a validated default network, including metered mobile data, when you continue through the GO LIVE startup guide. Your carrier or network provider may count these bytes or charge for them. Cloudflare receives the request and your IP address under its own policies. No stream key, selected streaming destination URL, account identifier, screen image, or audio is sent. The short estimate is kept in memory for up to 30 seconds; it does not test your streaming destination, receiver playback, or sustained capacity. A skipped, failed, timed-out, unavailable, unvalidated, or network-changed check keeps capacity UNKNOWN. Each later check may send another bounded sample of up to 256 KiB.",
                            color=p.muted,fontSize=11.compactSp)
                        Text(state.startupDetail,color=p.text,fontSize=12.compactSp)
                        problem?.let { Text(it,color=p.danger,fontSize=12.compactSp) }
                        when(stage) {
                            "DESTINATIONS" -> {
                                state.outputDestinations.forEach { dest ->
                                    StartupButton((if(dest.enabled) "SELECTED · " else "OFF · ")+dest.name+" · "+dest.detail,{
                                        if(dest.id==CustomDestinationPolicy.YOUTUBE_ID) {
                                            if(!dest.selectable) actions.onYouTubeSignIn() else actions.onToggleYouTubeSelection(!dest.enabled)
                                        } else if(!dest.selectable) editRtmp=state.customDestinations.firstOrNull{it.id==dest.id}
                                        else actions.onToggleCustomDestination(dest.id,!dest.enabled)
                                    },style=ClayButtonStyle.Raised,modifier=Modifier.fillMaxWidth())
                                }
                                state.customDestinations.forEach { record ->
                                    StartupButton("EDIT RTMP · ${record.displayName()}",{editRtmp=record},style=ClayButtonStyle.Raised)
                                }
                                StartupButton("ADD RTMP · URL AND KEY",{addingRtmp=true},style=ClayButtonStyle.Raised)
                                Text(if(state.liveSelection.customIds.isEmpty()) "Skipped · no manual RTMP selected" else "Saved selection · ${state.liveSelection.customIds.size} RTMP destination(s)",color=p.muted,fontSize=12.compactSp)
                                YouTubeDualVerticalSection(state.youTubeDualVertical,actions.onToggleYouTubeDualVertical,
                                    actions.onSaveYouTubeDualVertical,actions.onClearYouTubeDualKey)
                                Text(if(!state.youTubeDualVertical.enabled) "Skipped · optional vertical feed is off" else "Vertical key configuration only · Studio association unverified",color=p.muted,fontSize=12.compactSp)
                            }
                            "METADATA" -> StartupMetadataStep(state,actions)
                            "SCENES" -> StartupSceneStep(state, actions)
                            "PICTURE" -> {
                                Text("PICTURE PROCESSING · ${state.startupReview.outputs.joinToString { it.label }}",color=p.text,fontSize=13.compactSp,fontWeight=FontWeight.Bold)
                                if(state.startupReview.independent) {
                                    Text("This independent-encoder path supports Standard picture processing only. Enhanced/Custom grading is not attached on that path.",color=p.warning,fontSize=12.compactSp)
                                    StartupButton("USE STANDARD PICTURE PROCESSING",{actions.onVisualModeChange(com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode.STANDARD)},style=ClayButtonStyle.Raised)
                                    Text("Saved picture mode: ${state.visualMode.name}",color=p.text,fontSize=12.compactSp)
                                } else VisualQualityCard(state.visualMode,state.visualCustom,actions.onVisualModeChange,actions.onVisualCustomChange,actions.onVisualReset)
                                Text("Audio · ${state.audioMode} · Android permissions are still required",color=p.text,fontSize=12.compactSp)
                                listOf("BALANCED","MIC","GAME","BOTH").forEach { mode ->
                                    StartupButton("AUDIO · $mode",{actions.onAudioModeChange(mode)},style=ClayButtonStyle.Raised)
                                }
                            }
                            "OUTPUT" -> {
                                Text("VERIFY EVERY PLATFORM",color=p.text,fontSize=14.compactSp,fontWeight=FontWeight.Bold)
                                Text("Broadcast title: ${state.broadcastMetadata.title}\nYouTube visibility: ${state.broadcastMetadata.privacy.uppercase()}\nTags are local-only. RTMP metadata is configured at the receiving platform.\nShared picture processing: ${state.visualMode.name}",color=p.muted,fontSize=12.compactSp)
                                state.startupReview.concurrencyNote?.let { Text(it,color=p.muted,fontSize=12.compactSp) }
                                state.startupReview.resourceNote?.let { Text(it,color=p.muted,fontSize=12.compactSp) }
                                state.startupReview.networkNote?.let { Text(it,color=p.muted,fontSize=12.compactSp) }
                            }
                            else -> {
                                StartupOptions("Selection mode (all platforms)",StreamingMode.entries.map{it.label},state.streamingMode.label,
                                    { label -> StreamingMode.entries.firstOrNull{it.label==label}?.let(actions.onSelectStreamingMode) })
                                Text(if(state.streamingMode == StreamingMode.AUTO)
                                    "Smart Auto uses the production selector with fresh encoder evidence and any usable short upload sample. If capacity is UNKNOWN, the 720p30 policy target is not a measurement or guarantee. Review the aggregate demand below; the encoder is prepared only after consent."
                                    else "This mode uses saved values as its stated preference or ceiling. Review saved and selected values below; the encoder is prepared after consent.",
                                    color=p.muted,fontSize=12.compactSp)
                                if(stage=="ORIENTATION") {
                                    StartupButton("MATCH SELECTED OUTPUTS",actions.onMatchSelectedOutputs,
                                        enabled=state.startupReview.outputs.size>1 && !state.youTubeDualVertical.enabled,style=ClayButtonStyle.Raised)
                                    if(state.streamingMode == StreamingMode.AUTO) Text(
                                        "Resolution, frame rate, and bitrate remain policy-driven selections. Switch to Custom to set exact values before reviewing the full setup.",
                                        color=p.muted,fontSize=11.compactSp)
                                }
                            }
                        }
                        // Explicit identity and complete profile on EVERY output step; only selected platforms are editable.
                        if(stage in listOf("ORIENTATION","RESOLUTION","FRAMERATE","BITRATE","OUTPUT")) {
                            state.startupReview.outputs.forEach { row -> StartupOutputStep(row,stage,actions) }
                        }
                        Text(state.status,color=p.muted,fontSize=11.compactSp)
                    } else {
                        Text(state.startupDetail,color=if(stage=="ERROR")p.danger else p.text,fontSize=13.compactSp)
                        if(!terminal && stage!="REVIEW") {
                            CircularProgressIndicator(color=p.accent)
                            Text("Checkpoints advance only on real progress. Android permission dialogs require your confirmation. Hiding this guide does not cancel startup.",color=p.muted,fontSize=12.compactSp)
                        }
                    }
                    state.startupEncoderReport?.let { report ->
                        Text("ENCODER PREPARATION ACKNOWLEDGED (initial settings)",color=p.secondary,fontSize=12.compactSp,fontWeight=FontWeight.Bold)
                        Text(report,color=p.text,fontSize=12.compactSp,lineHeight=18.compactLineSp)
                        Text("This is local encoder preparation, not receiver verification. Live bitrate may subsequently change with manual requests or adaptation. Picture-filter attachment is not proved by this report.",color=p.muted,fontSize=11.compactSp)
                    }
                    if(stage=="LIVE" || stage=="PARTIAL") {
                        Text(state.diagOutputsLine,color=p.text,fontSize=12.compactSp)
                        Text("Check video and audio on every receiving platform. A local status is not authenticated receiver-side verification.",color=p.muted,fontSize=12.compactSp)
                    }
                    if(stage=="ERROR") Text("Retry requests fresh Android consent. Report the checkpoint and redacted diagnostics, never keys.",color=p.muted,fontSize=12.compactSp)
                    if(state.broadcastStarting || state.broadcastActive || !setup && !terminal) {
                        StartupButton("CANCEL STARTUP / STOP STREAM",actions.onStopLive,style=ClayButtonStyle.Raised)
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.compactSpace)) {
                    if(StartupGuide.previous(stage)!=null) StartupButton("BACK",actions.onBackStartupGuide,style=ClayButtonStyle.Raised,modifier=Modifier.weight(1f))
                    StartupButton("HIDE",actions.onDismissStartupGuide,style=ClayButtonStyle.Raised,modifier=Modifier.weight(1f))
                    StartupButton(when {
                        stage=="OUTPUT" -> "DONE · REVIEW PUBLICATION"
                        setup -> "DONE · NEXT"
                        stage in listOf("ERROR","STOPPED") -> "RETRY SETUP"
                        else -> "CLOSE"
                    },if(setup || stage in listOf("ERROR","STOPPED")) actions.onContinueStartupGuide else actions.onDismissStartupGuide,
                        enabled=problem==null,modifier=Modifier.weight(1.6f))
                }
            }
        }
    }
}

@Composable
private fun StartupOutputStep(row: StartupGuideOutput, stage:String, actions:StudioActions) {
    val p=LocalMgsPalette.current
    ClaySurface(shape=RoundedCornerShape(20.compactCorner), pigment = ClayPigment.Butter) {
        Column(Modifier.fillMaxWidth().padding(14.compactSpace),verticalArrangement=Arrangement.spacedBy(10.compactSpace)) {
            Text(row.label,color=p.text,fontSize=15.compactSp,fontWeight=FontWeight.Bold)
            ClayInstrumentBay(pigment = ClayPigment.forCard(1)) {
                ClaySectionLabel("Configuration · not yet applied")
                Text("Scene: ${row.sceneName} · ${row.requested.orientation.name}\nSaved: ${StartupGuide.profileLine(row.saved)}",color=p.muted,fontSize=11.compactSp)
                if(row.requested!=row.saved) Text("Required dual geometry: ${StartupGuide.profileLine(row.requested)}",color=p.warning,fontSize=11.compactSp)
                Text("Selected: ${row.selection.selected?.let(StartupGuide::profileLine) ?: "BLOCKED"}\n${row.route} · ${row.selection.reason}",color=if(row.selection.blocked)p.danger else p.text,fontSize=12.compactSp)
            }
            fun save(profile:DestinationProfile) { actions.onSaveDestinationProfile(row.id,profile) }
            // Start from effective geometry so unrelated quality edits cannot accidentally undo the dual feed's orientation/Fit.
            val current=row.requested
            when(stage) {
                "ORIENTATION" -> if(row.geometryLocked) Text("Required orientation is locked for this dual feed: ${current.orientation.name}",color=p.muted,fontSize=12.compactSp)
                    else StartupOptions("${row.label} · orientation",OutputOrientation.entries.map{it.name},current.orientation.name,{save(current.copy(orientation=OutputOrientation.valueOf(it)))})
                "RESOLUTION" -> StartupOptions("${row.label} · resolution",DestinationProfileRules.QUALITIES.toList(),current.quality,{save(current.copy(quality=it))})
                "FRAMERATE" -> StartupOptions("${row.label} · frame rate",listOf("30","60"),current.fps.toString(),{save(current.copy(fps=it.toInt()))},suffix=" FPS")
                "BITRATE" -> {
                    val values=(listOf(0,3500,6000,9000,12000,18000)+current.videoBitrateKbps).distinct().sorted()
                    fun bitrateLabel(value:Int)=if(value==0) "Auto target" else "$value kbps"
                    StartupOptions("${row.label} · video bitrate",values.map(::bitrateLabel),bitrateLabel(current.videoBitrateKbps),
                        { label -> values.firstOrNull{bitrateLabel(it)==label}?.let{save(current.copy(videoBitrateKbps=it))} })
                }
            }
            Text("Saved configuration · not yet encoder-applied",color=p.muted,fontSize=10.compactSp)
        }
    }
}

@Composable
private fun StartupMetadataStep(state:StudioUiState,actions:StudioActions) {
    val p=LocalMgsPalette.current
    val meta=state.broadcastMetadata
    Text(if(state.liveSelection.youtube) "YouTube Direct: title, description and visibility are sent when provisioning the reviewed event." else "RTMP-only: these fields are saved locally; set your published title/description/tags on the receiving platform.",color=p.text,fontSize=12.compactSp)
    ClayTextField(meta.title,{actions.onMetadataChange(meta.copy(title=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_TITLE)))},"Broadcast title")
    ClayTextField(meta.description,{actions.onMetadataChange(meta.copy(description=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_DESCRIPTION)))},"Description",singleLine=false)
    ClayTextField(meta.tags,{actions.onMetadataChange(meta.copy(tags=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_TAGS)))},"Tags · local only (not uploaded)")
    if(state.liveSelection.youtube) StartupOptions("YouTube visibility",BroadcastMetadata.PRIVACY_VALUES,meta.privacy,{actions.onMetadataChange(meta.copy(privacy=it))})
    Text("Changes save immediately. Tags are not transmitted by the current YouTube API integration or generic RTMP. For multiple destinations, only YouTube Direct receives the supported metadata; other platforms use their own dashboard settings.",color=p.muted,fontSize=12.compactSp)
}

/** Wrapping choices avoid squeezing seven bitrate targets into a single phone-width row. */
@Composable
private fun StartupOptions(title:String,options:List<String>,selected:String,onSelect:(String)->Unit,suffix:String="") {
    val p=LocalMgsPalette.current
    Text(title,color=p.muted,fontSize=12.compactSp,fontWeight=FontWeight.Bold)
    options.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.compactSpace)) {
            pair.forEach { option ->
                StartupButton((if(option==selected) "✓ " else "")+option+suffix,{onSelect(option)},
                    modifier=Modifier.weight(1f),
                    style=if(option==selected) ClayButtonStyle.Filled else ClayButtonStyle.Raised)
            }
            if(pair.size==1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Shared material control: retains the guide's actual validation and actions. */
@Composable
private fun StartupButton(label:String,onClick:()->Unit,modifier:Modifier=Modifier,
    enabled:Boolean=true,style:ClayButtonStyle=ClayButtonStyle.Filled) {
    ClayButton(label=label,onClick=onClick,modifier=modifier,enabled=enabled,style=style)
}

/** Per-platform reference scenes, edited in-place without leaving the startup toolchain. */
@Composable
private fun StartupSceneStep(state: StudioUiState, actions: StudioActions) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val p = LocalMgsPalette.current
    val libraryResult = remember(context) { runCatching { com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.library(context) } }
    val library = libraryResult.getOrNull()
    var editing by remember { mutableStateOf<String?>(null) }
    if (library == null) {
        Text("Scene library could not be loaded. Open Scenes to repair it before publishing.", color = p.danger)
        return
    }
    Text("Each platform broadcasts its assigned canvas. A portrait output does not crop another platform's landscape scene. Scene edits remain drafts until the next start or an explicit compatible Take.", color = p.muted)
    state.startupReview.outputs.forEach { row ->
        val portrait = row.requested.orientation == OutputOrientation.PORTRAIT
        ClaySurface {
            Column(Modifier.padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                Text("${row.label} · ${row.requested.orientation.name}", color = p.text, fontWeight = FontWeight.Bold)
                val selected = library.scenes.firstOrNull { it.id == row.requested.sceneId }
                Text("Assigned: ${selected?.name ?: "Choose a scene"}", color = p.primaryInk)
                library.scenes.filter { it.aspect.portrait == portrait }.forEach { scene ->
                    StartupButton((if (selected?.id == scene.id) "SELECTED · " else "USE · ") + scene.name, {
                        actions.onSaveDestinationProfile(row.id, row.requested.copy(sceneId = scene.id))
                    }, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
                }
                if (selected != null) StartupButton("EDIT CANVAS · ${selected.name}", { editing = selected.id }, style = ClayButtonStyle.Raised)
                StartupButton("CREATE ${row.requested.orientation.name} SCENE", {
                    val created = library.create()
                    library.setAspect(created.id, if (portrait) com.arcstream.studio.ui.model.SceneAspect.VERTICAL else com.arcstream.studio.ui.model.SceneAspect.HORIZONTAL)
                    if (com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.save(context)) {
                        actions.onSaveDestinationProfile(row.id, row.requested.copy(sceneId = created.id))
                        editing = created.id
                    }
                }, style = ClayButtonStyle.Raised)
            }
        }
    }
    editing?.let { id ->
        Dialog(onDismissRequest = { editing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            com.jubersaleem.mobilegamingstreamer.studio.ReferenceSceneStudio(false,
                onClose = { editing = null }, onOrientation = {}, initialEditorId = id, returnOnEditorClose = true)
        }
    }
}
