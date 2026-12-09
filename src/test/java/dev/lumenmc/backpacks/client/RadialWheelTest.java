package dev.lumenmc.backpacks.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RadialWheelTest {
    @Test
    void sectorsGoClockwiseFromTheTop() {
        assertEquals(0, RadialWheel.sectorAt(0, -50, 5, 10), "up is sector 0");
        assertEquals(1, RadialWheel.sectorAt(50, -15, 5, 10), "right-up is sector 1 (72 degrees)");
        assertEquals(2, RadialWheel.sectorAt(30, 45, 5, 10), "right-down is sector 2 (144)");
        assertEquals(3, RadialWheel.sectorAt(-30, 45, 5, 10), "left-down is sector 3 (216)");
        assertEquals(4, RadialWheel.sectorAt(-50, -15, 5, 10), "left-up is sector 4 (288)");
    }

    @Test
    void deadZoneAndEdges() {
        assertEquals(-1, RadialWheel.sectorAt(3, 3, 5, 10));
        assertEquals(0, RadialWheel.sectorAt(-1, -50, 5, 10), "just left of straight up is still sector 0");
        assertEquals(-1, RadialWheel.sectorAt(0, 0, 0, 10));
    }

    @Test
    void everySectorCenterMapsBackToItself() {
        for (int count = 1; count <= 8; count++) {
            for (int i = 0; i < count; i++) {
                int[] c = RadialWheel.centerOf(i, count, 60);
                assertEquals(i, RadialWheel.sectorAt(c[0], c[1], count, 10), "count " + count + " sector " + i);
            }
        }
    }
}
