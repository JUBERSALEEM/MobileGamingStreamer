package com.jubersaleem.mobilegamingstreamer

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
import com.jubersaleem.mobilegamingstreamer.overlay.ArcOverlayStyle
import com.jubersaleem.mobilegamingstreamer.studio.accounts.YouTubeDualVerticalSection

/** One source-labelled step at a time; saved, selected and encoder-prepared are distinct evidence. */
@Composable
internal fun StartupPipelineDialog(state: StudioUiState, actions: StudioActions) {
    CompositionLocalProvider(LocalMgsPalette provides ArcOverlayStyle.palette.copy(material = MgsMaterial.GLASS)) {
        StartupGuideContent(state, actions)
    }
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
        "METADATA" -> BroadcastMetadata.validate(state.broadcastMetadata)
        "OUTPUT" -> state.goLiveBlockReason ?: BroadcastMetadata.validate(state.broadcastMetadata) ?: state.startupReview.blockReason ?: state.startupReview.pictureBlock(state.visualMode,state.visualCustom)
        else -> null // A later step must remain reachable to repair an incompatible profile.
    }
    val title = if(setup) StartupGuide.label(stage) else when(stage) {
        "LIVE" -> "Service reports live · verify receivers"
        "PARTIAL" -> "Partly live · check every platform"
        "ERROR" -> "Startup needs attention"
        "STOPPED" -> "Startup / stream stopped"
        else -> "Startup checkpoint · ${stage.replace('_',' ')}"
    }
    Dialog(onDismissRequest = actions.onDismissStartupGuide,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(12.dp).widthIn(max=560.dp).fillMaxWidth().heightIn(max=720.dp),
            shape = RoundedCornerShape(24.dp), color = p.surface,
            border = BorderStroke(1.dp,p.edge)) {
            Column(Modifier.padding(18.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("BROADCAST STARTUP",color=p.muted,fontSize=10.sp,fontWeight=FontWeight.Bold)
                Text(title,color=p.text,fontSize=19.sp,fontWeight=FontWeight.Bold)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Platforms → Broadcast info → Orientation → Resolution → Frame rate → Video bitrate → Picture & audio → Verify → Consent → Encoder → Connection",
                        color=p.muted,fontSize=11.sp,lineHeight=17.sp)
                    if(setup) {
                        Text("Saved values are configuration only. Selected values reflect the current device/mode. Prepared values appear only after the service acknowledges an encoder.",color=p.muted,fontSize=12.sp)
                        Text(state.startupDetail,color=p.text,fontSize=12.sp)
                        problem?.let { Text(it,color=p.danger,fontSize=12.sp) }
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
                                Text(if(state.liveSelection.customIds.isEmpty()) "Skipped · no manual RTMP selected" else "Saved selection · ${state.liveSelection.customIds.size} RTMP destination(s)",color=p.muted,fontSize=12.sp)
                                YouTubeDualVerticalSection(state.youTubeDualVertical,actions.onToggleYouTubeDualVertical,
                                    actions.onSaveYouTubeDualVertical,actions.onClearYouTubeDualKey)
                                Text(if(!state.youTubeDualVertical.enabled) "Skipped · optional vertical feed is off" else "Vertical key configuration only · Studio association unverified",color=p.muted,fontSize=12.sp)
                            }
                            "METADATA" -> StartupMetadataStep(state,actions)
                            "PICTURE" -> {
                                Text("PICTURE PROCESSING · ${state.startupReview.outputs.joinToString { it.label }}",color=p.text,fontSize=13.sp,fontWeight=FontWeight.Bold)
                                if(state.startupReview.independent) {
                                    Text("This independent-encoder path supports Standard picture processing only. Enhanced/Custom grading is not attached on that path.",color=p.warning,fontSize=12.sp)
                                    StartupButton("USE STANDARD PICTURE PROCESSING",{actions.onVisualModeChange(com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode.STANDARD)},style=ClayButtonStyle.Raised)
                                    Text("Saved picture mode: ${state.visualMode.name}",color=p.text,fontSize=12.sp)
                                } else VisualQualityCard(state.visualMode,state.visualCustom,actions.onVisualModeChange,actions.onVisualCustomChange,actions.onVisualReset)
                                Text("Audio · ${state.audioMode} · Android permissions are still required",color=p.text,fontSize=12.sp)
                                listOf("BALANCED","MIC","GAME","BOTH").forEach { mode ->
                                    StartupButton("AUDIO · $mode",{actions.onAudioModeChange(mode)},style=ClayButtonStyle.Raised)
                                }
                            }
                            "OUTPUT" -> {
                                Text("VERIFY EVERY PLATFORM",color=p.text,fontSize=14.sp,fontWeight=FontWeight.Bold)
                                Text("Broadcast title: ${state.broadcastMetadata.title}\nYouTube visibility: ${state.broadcastMetadata.privacy.uppercase()}\nTags are local-only. RTMP metadata is configured at the receiving platform.\nShared picture processing: ${state.visualMode.name}",color=p.muted,fontSize=12.sp)
                                state.startupReview.concurrencyNote?.let { Text(it,color=p.muted,fontSize=12.sp) }
                            }
                            else -> {
                                StartupOptions("Selection mode (all platforms)",StreamingMode.entries.map{it.label},state.streamingMode.label,
                                    { label -> StreamingMode.entries.firstOrNull{it.label==label}?.let(actions.onSelectStreamingMode) })
                                Text("Custom requests your saved profile exactly. Adaptive modes may select a safer resolution/FPS. Both values are shown under each named platform.",color=p.muted,fontSize=12.sp)
                                if(stage=="ORIENTATION") {
                                    StartupButton("MATCH SELECTED OUTPUTS",actions.onMatchSelectedOutputs,
                                        enabled=state.startupReview.outputs.size>1 && !state.youTubeDualVertical.enabled,style=ClayButtonStyle.Raised)
                                }
                            }
                        }
                        // Explicit identity and complete profile on EVERY output step; only selected platforms are editable.
                        if(stage in listOf("ORIENTATION","RESOLUTION","FRAMERATE","BITRATE","OUTPUT")) {
                            state.startupReview.outputs.forEach { row -> StartupOutputStep(row,stage,actions) }
                        }
                        Text(state.status,color=p.muted,fontSize=11.sp)
                    } else {
                        Text(state.startupDetail,color=if(stage=="ERROR")p.danger else p.text,fontSize=13.sp)
                        if(!terminal && stage!="REVIEW") {
                            CircularProgressIndicator(color=p.accent)
                            Text("Checkpoints advance only on real progress. Android permission dialogs require your confirmation. Hiding this guide does not cancel startup.",color=p.muted,fontSize=12.sp)
                        }
                    }
                    state.startupEncoderReport?.let { report ->
                        Text("ENCODER PREPARATION ACKNOWLEDGED (initial settings)",color=p.secondary,fontSize=12.sp,fontWeight=FontWeight.Bold)
                        Text(report,color=p.text,fontSize=12.sp,lineHeight=18.sp)
                        Text("This is local encoder preparation, not receiver verification. Live bitrate may subsequently change with manual requests or adaptation. Picture-filter attachment is not proved by this report.",color=p.muted,fontSize=11.sp)
                    }
                    if(stage=="LIVE" || stage=="PARTIAL") {
                        Text(state.diagOutputsLine,color=p.text,fontSize=12.sp)
                        Text("Check video and audio on every receiving platform. A local status is not authenticated receiver-side verification.",color=p.muted,fontSize=12.sp)
                    }
                    if(stage=="ERROR") Text("Retry requests fresh Android consent. Report the checkpoint and redacted diagnostics, never keys.",color=p.muted,fontSize=12.sp)
                    if(state.broadcastStarting || state.broadcastActive || !setup && !terminal) {
                        StartupButton("CANCEL STARTUP / STOP STREAM",actions.onStopLive,style=ClayButtonStyle.Raised)
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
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
    Surface(color=p.surfaceDeep,shape=RoundedCornerShape(16.dp),border=BorderStroke(1.dp,p.edge)) {
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(row.label,color=p.text,fontSize=15.sp,fontWeight=FontWeight.Bold)
            Text("Saved: ${StartupGuide.profileLine(row.saved)}",color=p.muted,fontSize=11.sp)
            if(row.requested!=row.saved) Text("Required dual geometry: ${StartupGuide.profileLine(row.requested)}",color=p.warning,fontSize=11.sp)
            Text("Selected: ${row.selection.selected?.let(StartupGuide::profileLine) ?: "BLOCKED"}\n${row.route} · ${row.selection.reason}",color=if(row.selection.blocked)p.danger else p.text,fontSize=12.sp)
            fun save(profile:DestinationProfile) { actions.onSaveDestinationProfile(row.id,profile) }
            // Start from effective geometry so unrelated quality edits cannot accidentally undo the dual feed's orientation/Fit.
            val current=row.requested
            when(stage) {
                "ORIENTATION" -> if(row.geometryLocked) Text("Required orientation is locked for this dual feed: ${current.orientation.name}",color=p.muted,fontSize=12.sp)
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
            Text("Saved configuration · not yet encoder-applied",color=p.muted,fontSize=10.sp)
        }
    }
}

@Composable
private fun StartupMetadataStep(state:StudioUiState,actions:StudioActions) {
    val p=LocalMgsPalette.current
    val meta=state.broadcastMetadata
    Text(if(state.liveSelection.youtube) "YouTube Direct: title, description and visibility are sent when provisioning the reviewed event." else "RTMP-only: these fields are saved locally; set your published title/description/tags on the receiving platform.",color=p.text,fontSize=12.sp)
    ClayTextField(meta.title,{actions.onMetadataChange(meta.copy(title=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_TITLE)))},"Broadcast title")
    ClayTextField(meta.description,{actions.onMetadataChange(meta.copy(description=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_DESCRIPTION)))},"Description",singleLine=false)
    ClayTextField(meta.tags,{actions.onMetadataChange(meta.copy(tags=BroadcastMetadata.cap(it,BroadcastMetadata.MAX_TAGS)))},"Tags · local only (not uploaded)")
    if(state.liveSelection.youtube) StartupOptions("YouTube visibility",BroadcastMetadata.PRIVACY_VALUES,meta.privacy,{actions.onMetadataChange(meta.copy(privacy=it))})
    Text("Changes save immediately. Tags are not transmitted by the current YouTube API integration or generic RTMP. For multiple destinations, only YouTube Direct receives the supported metadata; other platforms use their own dashboard settings.",color=p.muted,fontSize=12.sp)
}

/** Wrapping choices avoid squeezing seven bitrate targets into a single phone-width row. */
@Composable
private fun StartupOptions(title:String,options:List<String>,selected:String,onSelect:(String)->Unit,suffix:String="") {
    val p=LocalMgsPalette.current
    Text(title,color=p.muted,fontSize=12.sp,fontWeight=FontWeight.Bold)
    options.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            pair.forEach { option ->
                StartupButton((if(option==selected) "✓ " else "")+option+suffix,{onSelect(option)},
                    modifier=Modifier.weight(1f),
                    style=if(option==selected) ClayButtonStyle.Filled else ClayButtonStyle.Raised)
            }
            if(pair.size==1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Flat ARC controls: the guide itself never depends on the app's clay/neumorphic material. */
@Composable
private fun StartupButton(label:String,onClick:()->Unit,modifier:Modifier=Modifier,
    enabled:Boolean=true,style:ClayButtonStyle=ClayButtonStyle.Filled) {
    val p=LocalMgsPalette.current
    val filled=style==ClayButtonStyle.Filled
    androidx.compose.material3.OutlinedButton(onClick=onClick,enabled=enabled,
        modifier=modifier.heightIn(min=48.dp),shape=RoundedCornerShape(12.dp),
        border=BorderStroke(1.dp,if(filled)p.accent else p.edge),
        contentPadding=PaddingValues(horizontal=10.dp,vertical=10.dp),
        colors=androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
            containerColor=if(filled)p.primary else p.surfaceDeep,
            contentColor=if(filled)p.onPrimary else p.text)) {
        Text(label,fontSize=11.sp,fontWeight=FontWeight.Bold)
    }
}
