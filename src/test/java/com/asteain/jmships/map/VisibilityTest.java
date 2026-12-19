package com.asteain.jmships.map;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibilityTest {
    /** JourneyMap's slice -3. */
    private static final int MIN = -48, MAX = -33;
    /** The level of the ship's top block in most cases below. */
    private static final int SHIP = -46;

    /** One column of the world at (0, 0): some stone, some glass. */
    private static final class Column implements WorldColumns {
        private final Set<Integer> stone = new HashSet<>();
        private final Set<Integer> glass = new HashSet<>();

        Column stone(int from, int to) {
            for (int y = from; y <= to; y++) stone.add(y);
            return this;
        }

        Column glass(int y) {
            glass.add(y);
            return this;
        }

        @Override
        public int top(int x, int z) {
            int top = Integer.MIN_VALUE;
            if (x == 0 && z == 0) {
                for (final int y : stone) top = Math.max(top, y);
                for (final int y : glass) top = Math.max(top, y);
            }
            return top;
        }

        @Override
        public boolean drawn(int x, int y, int z) {
            return x == 0 && z == 0 && stone.contains(y);
        }
    }

    @Test
    void aTopOnABlockBoundaryBelongsToTheBlockBelow() {
        assertEquals(69, Visibility.level(60, 10.0F));
        assertEquals(70, Visibility.level(60, 10.4F));
    }

    @Test
    void aPictureHoldsItsLevelsUntilATopCrossesABlockBoundary() {
        // A level ship hovering at 69.98: its tops are just under a boundary, so 0.02 up already changes their levels.
        final Visibility.Levels flat = Visibility.levels(69.98, new byte[]{1, 1, 0}, new float[]{1.0F, 2.0F, 0.5F});
        assertTrue(flat.hold(69.98));
        assertTrue(flat.hold(69.01));
        assertFalse(flat.hold(70.02));
        assertFalse(flat.hold(68.95));
        // A tilted ship: the top in the middle (at 70.95) crosses first, not the highest or the lowest one.
        final Visibility.Levels tilted = Visibility.levels(64.0, new byte[]{1, 1, 1}, new float[]{0.3F, 6.95F, 9.5F});
        assertTrue(tilted.hold(64.04));
        assertFalse(tilted.hold(64.06));
        assertTrue(tilted.hold(63.71));
        assertFalse(tilted.hold(63.69));
        // Nothing drawn: no height changes anything.
        assertTrue(Visibility.levels(64.0, new byte[]{0}, new float[]{1.0F}).hold(1000));
    }

    @Test
    void onTheSurfaceMapOnlyWhatIsAboveHides() {
        assertTrue(Visibility.openSky(new Column(), 0, 0, SHIP));
        assertTrue(Visibility.openSky(new Column().stone(-61, -50), 0, 0, SHIP));
        assertTrue(Visibility.openSky(new Column().stone(SHIP, SHIP), 0, 0, SHIP));
        assertFalse(Visibility.openSky(new Column().stone(-38, -38), 0, 0, SHIP));
        assertTrue(Visibility.openSky(new Column().glass(-38), 0, 0, SHIP));
        assertFalse(Visibility.openSky(new Column().stone(-40, -40).glass(-38), 0, 0, SHIP));
    }

    @Test
    void underTheOpenSkyTheCaveMapShowsADimmedSurface() {
        assertEquals(Visibility.DIMMED, Visibility.inCave(new Column(), 0, 0, SHIP, MIN, MAX));
        assertEquals(Visibility.DIMMED, Visibility.inCave(new Column().stone(-61, -61), 0, 0, -60, MIN, MAX));
        assertEquals(Visibility.HIDDEN, Visibility.inCave(new Column(), 0, 0, -30, MIN, MAX));
    }

    @Test
    void aShipInAHangarShowsOnTheCaveMapOfItsSlice() {
        // A roof inside the slice.
        assertEquals(Visibility.SHOWN, Visibility.inCave(new Column().stone(-38, -38), 0, 0, SHIP, MIN, MAX));
        // An island above the slice.
        assertEquals(Visibility.SHOWN, Visibility.inCave(new Column().stone(-30, -20), 0, 0, SHIP, MIN, MAX));
        // Looked at from the slice above, the ship is below the slice at the bottom of an open shaft.
        assertEquals(Visibility.SHOWN, Visibility.inCave(new Column().stone(-10, -10), 0, 0, SHIP, -32, -17));
    }

    @Test
    void aRoofedShaftIsFollowedNoMoreThan64BlocksBelowTheSlice() {
        // The player is at slice 64..79; a roof above the slice covers an otherwise empty shaft.
        final Column shaft = new Column().stone(80, 80);
        assertEquals(Visibility.SHOWN, Visibility.inCave(shaft, 0, 0, 0, 64, 79));
        assertEquals(Visibility.HIDDEN, Visibility.inCave(shaft, 0, 0, -1, 64, 79));
    }

    @Test
    void whatTheCaveMapWouldNotDrawIsHidden() {
        // Above the slice.
        assertEquals(Visibility.HIDDEN, Visibility.inCave(new Column().stone(-20, -20), 0, 0, -32, MIN, MAX));
        // A walkway between the roof and the ship: the map shows the walkway.
        assertEquals(Visibility.HIDDEN, Visibility.inCave(new Column().stone(-38, -38).stone(-42, -42), 0, 0, SHIP, MIN, MAX));
        // Buried.
        assertEquals(Visibility.HIDDEN, Visibility.inCave(new Column().stone(-45, -38), 0, 0, SHIP, MIN, MAX));
        // Below the slice, under rock.
        assertEquals(Visibility.HIDDEN, Visibility.inCave(new Column().stone(-38, -38).stone(-55, -52), 0, 0, -60, MIN, MAX));
    }

    /**
     * Far from the player the world under a ship is often not loaded on the client. {@link LevelColumns} then gets the
     * bottom of the world from Minecraft as the top of the column and air for every block: that must read as open sky, not
     * as a roof.
     */
    @Test
    void overGroundTheClientHasNotLoadedAShipIsUnderTheOpenSky() {
        final WorldColumns unloaded = new WorldColumns() {
            @Override
            public int top(int x, int z) {
                return -65;
            }

            @Override
            public boolean drawn(int x, int y, int z) {
                return false;
            }
        };
        assertTrue(Visibility.openSky(unloaded, 1000, -2000, 150));
        // The cave map of the player's slice (64 to 79) leaves out a ship that flies above it, as it would a block there.
        assertEquals(Visibility.HIDDEN, Visibility.inCave(unloaded, 1000, -2000, 150, 64, 79));
        assertEquals(Visibility.DIMMED, Visibility.inCave(unloaded, 1000, -2000, 70, 64, 79));
    }

    @Test
    void aPictureIsMaskedPixelByPixel() {
        // Two pixels side by side at world x 0 and 1: the first under a roof, the second in the open; a third without a ship.
        final ShipCanvas canvas = new ShipCanvas(0, 0, 3, 1);
        final byte[] colors = new byte[9];
        final float[] heights = new float[9];
        colors[0] = 5;
        colors[1] = 5;
        heights[0] = heights[1] = 1.0F;
        final byte[] shown = new byte[9];
        final Column roofed = new Column().stone(-38, -38);

        Visibility.surface(canvas, SHIP, colors, heights, roofed, shown);
        assertArrayEquals(new byte[]{Visibility.HIDDEN, Visibility.SHOWN, 0, 0, 0, 0, 0, 0, 0}, shown);

        Visibility.cave(canvas, SHIP, colors, heights, roofed, MIN, MAX, shown);
        assertArrayEquals(new byte[]{Visibility.SHOWN, Visibility.DIMMED, 0, 0, 0, 0, 0, 0, 0}, shown);
    }

    @Test
    void projectedPixelsMeetTheRoofInWorldCoordinatesOnAnOffsetCanvas() {
        // The left block is at (-1, 0), the right at (0, 0) under the only roof.
        final ShipVoxels pair = new ShipVoxels(0, 0, 0, 2, 1, 1, new byte[]{5, 6});
        final ShipPose pose = new ShipPose(-1, SHIP, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 1);
        final ShipCanvas canvas = new ShipCanvas(-2, -1, 3, 1);
        final byte[] colors = new byte[9];
        final float[] heights = new float[9];
        final byte[] shown = new byte[9];
        final Column roofed = new Column().stone(-38, -38);

        Projector.project(pair, pose, canvas, colors, heights);
        assertArrayEquals(new byte[]{0, 0, 0, 0, 5, 6, 0, 0, 0}, colors);

        Visibility.surface(canvas, pose.py(), colors, heights, roofed, shown);
        assertArrayEquals(new byte[]{0, 0, 0, 0, Visibility.SHOWN, Visibility.HIDDEN, 0, 0, 0}, shown);

        Visibility.cave(canvas, pose.py(), colors, heights, roofed, MIN, MAX, shown);
        assertArrayEquals(new byte[]{0, 0, 0, 0, Visibility.DIMMED, Visibility.SHOWN, 0, 0, 0}, shown);
    }

    @Test
    void aFinerPictureStillAsksAboutTheWorldBlockUnderEachPixel() {
        // Two pixels to a block: the four pixels of the first row sit on world x 0, 0, 1, 1, and only x 0 is roofed.
        final ShipCanvas canvas = new ShipCanvas(0, 0, 2, 2);
        final byte[] colors = new byte[16];
        final float[] heights = new float[16];
        for (int x = 0; x < 4; x++) {
            colors[x] = 5;
            heights[x] = 1.0F;
        }
        final byte[] shown = new byte[16];
        final Column roofed = new Column().stone(-38, -38);

        Visibility.surface(canvas, SHIP, colors, heights, roofed, shown);
        assertArrayEquals(new byte[]{Visibility.HIDDEN, Visibility.HIDDEN, Visibility.SHOWN, Visibility.SHOWN}, java.util.Arrays.copyOf(shown, 4));

        Visibility.cave(canvas, SHIP, colors, heights, roofed, MIN, MAX, shown);
        assertArrayEquals(new byte[]{Visibility.SHOWN, Visibility.SHOWN, Visibility.DIMMED, Visibility.DIMMED}, java.util.Arrays.copyOf(shown, 4));
    }
}
