package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test

class DestinationDeliveryIsolationTest {
    @Test fun failedFirstDestinationCannotKillHealthySiblingEnqueue() {
        val sent=ArrayList<String>();val failed=ArrayList<String>()
        assertEquals(1,DestinationDeliveryIsolation.deliver(listOf("bad","healthy"), { if(it=="bad") throw IllegalStateException();sent.add(it) }, { id,_->failed.add(id) }))
        assertEquals(listOf("healthy"),sent);assertEquals(listOf("bad"),failed)
    }
    @Test fun failedObserverCannotTurnOneTransportFaultIntoCodecFailure() {
        var healthy=0
        assertEquals(1,DestinationDeliveryIsolation.deliver(listOf(0,1),{if(it==0) throw IllegalStateException();healthy++},{_,_->throw IllegalArgumentException()}))
        assertEquals(1,healthy)
    }
    @Test fun multipleFailuresAndRecoveryRetainNoQueue() {
        repeat(10000) { iteration ->
            var sent=0
            val failures=DestinationDeliveryIsolation.deliver(listOf(1,2,3),{if(iteration%2==0 && it!=3) throw IllegalStateException();sent++},{_,_->})
            assertEquals(if(iteration%2==0)2 else 0,failures);assertEquals(if(iteration%2==0)1 else 3,sent)
        }
    }
}
