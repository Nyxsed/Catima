package protect.card_locker;

import androidx.annotation.NonNull;

import java.util.Objects;

/**
 * A geographic location (latitude/longitude) associated with a loyalty card.
 * A card can have multiple locations, for example different branches of a store.
 */
public class LoyaltyCardLocation {
    public final double latitude;
    public final double longitude;

    public LoyaltyCardLocation(double latitude, double longitude) {
        if (Double.isNaN(latitude) || Double.isNaN(longitude)
                || Double.isInfinite(latitude) || Double.isInfinite(longitude)
                || latitude < -90.0 || latitude > 90.0
                || longitude < -180.0 || longitude > 180.0) {
            throw new IllegalArgumentException("Invalid coordinates: " + latitude + ", " + longitude);
        }

        this.latitude = latitude;
        this.longitude = longitude;
    }

    public static LoyaltyCardLocation fromLocation(android.location.Location location) {
        return new LoyaltyCardLocation(location.getLatitude(), location.getLongitude());
    }

    /**
     * Returns the great-circle distance in meters between this location and the given coordinates.
     */
    public double distanceTo(double otherLatitude, double otherLongitude) {
        double earthRadius = 6371000.0;
        double lat1 = Math.toRadians(latitude);
        double lat2 = Math.toRadians(otherLatitude);
        double deltaLat = Math.toRadians(otherLatitude - latitude);
        double deltaLon = Math.toRadians(otherLongitude - longitude);

        double a = Math.sin(deltaLat / 2.0) * Math.sin(deltaLat / 2.0)
                + Math.cos(lat1) * Math.cos(lat2)
                * Math.sin(deltaLon / 2.0) * Math.sin(deltaLon / 2.0);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));

        return earthRadius * c;
    }

    public double distanceTo(@NonNull LoyaltyCardLocation other) {
        return distanceTo(other.latitude, other.longitude);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LoyaltyCardLocation)) return false;
        LoyaltyCardLocation that = (LoyaltyCardLocation) o;
        return Double.compare(that.latitude, latitude) == 0
                && Double.compare(that.longitude, longitude) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(latitude, longitude);
    }

    @NonNull
    @Override
    public String toString() {
        return "LoyaltyCardLocation{" + latitude + ", " + longitude + "}";
    }
}
