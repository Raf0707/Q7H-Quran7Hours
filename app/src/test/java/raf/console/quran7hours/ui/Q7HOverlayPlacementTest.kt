package raf.console.quran7hours.ui

import org.junit.Assert.*
import org.junit.Test

class Q7HOverlayPlacementTest {
    @Test fun commonPhoneAndTabletViewports() {
        val sizes = listOf(360 to 640, 480 to 800, 720 to 1280,
            1080 to 2400, 800 to 1280, 1200 to 1920)
        sizes.forEach { (width,height) ->
            val paletteWidth=(width * .8).toInt()
            val paletteHeight=60
            val p=Q7HOverlayPlacement.Rect((width-paletteWidth)/2,
                (height * .7).toInt(),(width+paletteWidth)/2, (height*.7).toInt()+110)
            for (step in 0..10) {
                val y=Q7HOverlayPlacement.paletteY(height,paletteHeight,
                    step/10f,(width-paletteWidth)/2,paletteWidth,p,8)
                assertTrue("$width x $height y=$y",y in 0..height-paletteHeight)
            }
        }
    }
    @Test fun avoidsOverlappingPlayerWhenRoomAbove() {
        val player = Q7HOverlayPlacement.Rect(60, 700, 380, 850)
        val y = Q7HOverlayPlacement.paletteY(1000, 68, .77f, 80, 310, player, 8)
        assertTrue(y + 68 + 8 <= player.top || y >= player.bottom + 8)
    }
    @Test fun avoidsOverlappingPlayerWhenRoomBelow() {
        val player = Q7HOverlayPlacement.Rect(0, 120, 400, 320)
        val y = Q7HOverlayPlacement.paletteY(1000, 75, .2f, 45, 310, player, 8)
        assertTrue(y >= 328 || y + 83 <= 120)
    }
    @Test fun neverLeavesViewport() {
        listOf(-1f,0f,.2f,.8f,1f,2f).forEach { fraction ->
            val y = Q7HOverlayPlacement.paletteY(500, 88, fraction, 25, 180,
                Q7HOverlayPlacement.Rect(0,400,310,490))
            assertTrue(y in 0..412)
        }
    }
    @Test fun ignoresPlayerOutsideHorizontalSpan() {
        val y=Q7HOverlayPlacement.paletteY(600, 40, .5f, 0, 50,
            Q7HOverlayPlacement.Rect(55, 200, 150, 400))
        assertEquals(280,y)
    }
}
