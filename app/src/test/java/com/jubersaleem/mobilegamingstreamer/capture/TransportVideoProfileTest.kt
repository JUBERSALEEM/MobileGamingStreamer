package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class TransportVideoProfileTest {
    @Test fun everyReconnectUsesItsCurrentProfileAndQueueRate() {
        data class Client(var width: Int = 0, var height: Int = 0, var fps: Int = 0, var capacity: Int = 0)
        fun connect(profile: TransportVideoProfile): Client {
            val client = Client()
            profile.apply({ w, h -> client.width = w; client.height = h },
                { client.fps = it }, { client.capacity = it })
            return client
        }
        val first = connect(TransportVideoProfile(1920, 1080, 60))
        val second = connect(TransportVideoProfile(720, 1280, 30))
        val third = connect(TransportVideoProfile(2560, 1440, 60))
        assertEquals(Client(1920, 1080, 60, VideoBacklogPolicy.queueCapacityFor(60)), first)
        assertEquals(Client(720, 1280, 30, VideoBacklogPolicy.queueCapacityFor(30)), second)
        assertEquals(Client(2560, 1440, 60, VideoBacklogPolicy.queueCapacityFor(60)), third)
    }
}
