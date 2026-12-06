package com.jubersaleem.mobilegamingstreamer.capture
import android.opengl.EGLDisplay
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLSurface
import com.arcstream.studio.ui.model.SceneState
internal class DirectSceneGlRenderer { fun build():Boolean = TODO(); fun release() {}; fun draw(id:String,w:Int,h:Int,scene:SceneState,transition:Any?,tex:Int,matrix:FloatArray,sw:Int,sh:Int):Boolean=TODO() }
internal class IsolatedEncoderSurface(display:EGLDisplay, config:EGLConfig, parent:EGLContext, window:EGLSurface, width:Int,height:Int,onPresented:(Long)->Unit,onFailure:()->Unit) {
 fun submit(pts:Long,draw:()->Boolean):Boolean=TODO(); fun retireProducer(){}; fun awaitCompletion(){}; fun invalidate(){}
}
internal class AsiCoordinator {
 data class ManualBitrateRequest(val groupId:String,val requestedBps:Int,val lastTargetBps:Int?,val sharesNetworkEncoder:Boolean)
 data class BitrateEvidence(val output:EncoderOutputEvidence.Window?)
 data class ManualBitratePlan(val result:String)
 data class Plan(val manualBitrates:Map<String,ManualBitratePlan>,val executedBitrates:Map<String,BitrateEvidence>)
 fun observeEncodedOutput(id:String,window:EncoderOutputEvidence.Window) {}
 fun snapshot():Plan=TODO()
}
internal object AsiManualBitrateActuation {
 data class Group(val request:AsiCoordinator.ManualBitrateRequest,val activeMembers:List<String>)
 data class Result(val submittedGroups:Map<String,Int>)
 fun apply(now:Long,asi:AsiCoordinator,groups:List<Group>,clock:()->Long,retune:(String,Int)->Boolean):Result=TODO()
}
