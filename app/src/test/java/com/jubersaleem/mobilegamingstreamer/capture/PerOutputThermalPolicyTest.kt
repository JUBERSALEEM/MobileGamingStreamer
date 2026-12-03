package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test

class PerOutputThermalPolicyTest {
    private fun signals(slow:Boolean=false)=listOf(PerOutputThermalPolicy.Signal("heavy",200,slow),PerOutputThermalPolicy.Signal("light",100,false))
    @Test fun localBackpressureDoesNotPunishSibling() {
        val p=PerOutputThermalPolicy();p.update(0,0,0,signals(true));val d=p.update(2000,0,2000,signals(true))
        assertEquals(1,d.getValue("heavy").slots);assertEquals(2,d.getValue("light").slots)
    }
    @Test fun sustainedSevereCoordinatesOneSharedDeviceBudget() {
        val p=PerOutputThermalPolicy();assertEquals(2,p.update(0,3,0,signals()).getValue("heavy").slots)
        val d=p.update(10000,3,10000,signals());assertEquals(1,d.getValue("heavy").slots);assertEquals(2,d.getValue("light").slots)
    }
    @Test fun dormantHigherProfileDoesNotConsumeActiveGroupsThermalBudget() {
        val p=PerOutputThermalPolicy()
        val demand=listOf(PerOutputThermalPolicy.Signal("dormant-high-profile",0,false),PerOutputThermalPolicy.Signal("active",100,false))
        p.update(0,3,0,demand)
        val d=p.update(10000,3,10000,demand)
        assertEquals(2,d.getValue("dormant-high-profile").slots);assertEquals(1,d.getValue("active").slots)
    }
    @Test fun criticalPressureImmediatelyConstrainsAvoidableWorkNotQuality() {
        val d=PerOutputThermalPolicy().update(0,4,0,signals());assertTrue(d.values.all { it.slots==1 && it.qualityChangeAdvisory })
        assertTrue(d.values.all { it.reason.contains("encoded profile unchanged") })
    }
    @Test fun recoveryRequiresKnownCoolAndStableWindow() {
        val p=PerOutputThermalPolicy();p.update(0,4,0,signals());p.update(2000,0,2000,signals())
        assertEquals(1,p.update(61999,0,61999,signals()).getValue("heavy").slots)
        assertEquals(2,p.update(62000,0,62000,signals()).getValue("heavy").slots)
    }
    @Test fun missingOrStaleDataNeverClaimsGlobalRecovery() {
        val p=PerOutputThermalPolicy();p.update(0,4,0,signals())
        assertEquals(1,p.update(200000,null,null,signals()).getValue("heavy").slots)
        assertEquals(1,p.update(300000,0,0,signals()).getValue("heavy").slots)
    }
    @Test fun flickeringPressureDoesNotOscillate() {
        val p=PerOutputThermalPolicy();repeat(20) { i->
            val d=p.update(i*1000L,if(i%2==0)3 else 0,i*1000L,signals())
            assertTrue(d.values.all { it.slots==2 })
        }
    }
    @Test fun retirementAndRestartHaveIndependentHistory() {
        val p=PerOutputThermalPolicy();p.update(0,4,0,signals());p.update(10000,0,10000,emptyList())
        assertTrue(p.update(20000,0,20000,signals()).values.all { it.slots==2 })
    }
    @Test fun localRecoveryWorksWithoutThermalSensors() {
        val p=PerOutputThermalPolicy();p.update(0,null,null,signals(true));p.update(2000,null,null,signals(true))
        p.update(4000,null,null,signals());assertEquals(2,p.update(64000,null,null,signals()).getValue("heavy").slots)
    }
    @Test fun reducingSlotLimitNeverRevokesExistingLeases() {
        val m=OutputFrameMailbox();val a=m.acquire()!!;val b=m.acquire()!!;m.setLimit(1)
        m.publish(a,1,1);m.publish(b,2,2);assertNull(m.acquire());m.complete(m.take()!!);assertNull(m.acquire())
        m.complete(m.take()!!);assertNotNull(m.acquire())
    }
}
