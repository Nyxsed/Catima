package protect.card_locker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class LoyaltyCardLocationTest {
    @Test
    public void distanceToComputesGreatCircleDistance() {
        LoyaltyCardLocation origin = new LoyaltyCardLocation(0.0, 0.0);
        LoyaltyCardLocation oneDegreeNorth = new LoyaltyCardLocation(1.0, 0.0);

        // One degree of latitude is roughly 111.2 km
        assertEquals(111195.0, origin.distanceTo(oneDegreeNorth), 100.0);
        assertEquals(0.0, origin.distanceTo(0.0, 0.0), 0.001);
    }

    @Test
    public void rejectsInvalidCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> new LoyaltyCardLocation(91.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new LoyaltyCardLocation(0.0, 181.0));
        assertThrows(IllegalArgumentException.class, () -> new LoyaltyCardLocation(Double.NaN, 0.0));
    }
}
