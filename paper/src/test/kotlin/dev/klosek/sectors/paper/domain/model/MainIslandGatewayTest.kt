package dev.klosek.sectors.paper.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class MainIslandGatewayTest {
    @Test
    fun gatewayTowardAnOuterIslandIsTheOneOnThatSide() {
        assertEquals(expected = MainIslandGateway(x = 96, z = 0), actual = MainIslandGateway.toward(x = 1000.0, z = 0.0))
        assertEquals(expected = MainIslandGateway(x = 91, z = 29), actual = MainIslandGateway.toward(x = 1000.0, z = 330.0))
        assertEquals(expected = MainIslandGateway(x = -1, z = 96), actual = MainIslandGateway.toward(x = 0.0, z = 1000.0))
        assertEquals(expected = MainIslandGateway(x = 0, z = -96), actual = MainIslandGateway.toward(x = 0.0, z = -1000.0))
    }

    @Test
    fun directionsJustOnEitherSideOfTheWestAxisShareOneGateway() {
        assertEquals(expected = MainIslandGateway(x = -96, z = -1), actual = MainIslandGateway.toward(x = -1000.0, z = 1.0))
        assertEquals(expected = MainIslandGateway(x = -96, z = -1), actual = MainIslandGateway.toward(x = -1000.0, z = -1.0))
    }
}
